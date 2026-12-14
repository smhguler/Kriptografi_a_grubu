package gf2m.ui;

import gf2m.GF2m;
import javafx.animation.PauseTransition;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.beans.property.StringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.MenuButton;
import javafx.scene.control.MenuItem;
import javafx.scene.control.SeparatorMenuItem;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.util.Duration;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.function.Consumer;

/**
 * Requirement 2 view: Live finite-field multiplication with cached log tables,
 * full-width Shift-and-XOR reduction trace, collapsible secondary info, and toolbar history menu.
 */
final class MultiplyView extends BorderPane {

    static final class MulStep {
        final String step;
        final String bitB;
        final String currentA;
        final String reduced;
        final String accAfter;

        MulStep(String step, String bitB, String currentA, String reduced, String accAfter) {
            this.step = step;
            this.bitB = bitB;
            this.currentA = currentA;
            this.reduced = reduced;
            this.accAfter = accAfter;
        }
    }

    record HistoryEntry(int poly, int a, int b, int product, String label) {
    }

    private final ObjectProperty<GF2m> activeField;
    private final StringProperty varSymbol;
    private final Consumer<GF2m> fieldSetter;

    final TextField fieldA = new TextField("0b110");
    final TextField fieldB = new TextField("0b111");
    final Button swapBtn = new Button("⇄");
    final Label previewA = new Label();
    final Label previewB = new Label();
    final Label errorBanner = new Label();

    final MenuButton quickMenu = new MenuButton("Örnekler");
    final MenuButton historyMenu = new MenuButton("Geçmiş (0)");

    final Label resPoly = new Label("—");
    final Label resHex = new Label("—");
    final Label resBin = new Label("—");
    final Label resDec = new Label("—");
    final Label resPowers = new Label("—");
    final Button extrasToggleBtn = new Button("Diğer: a ⊕ b ve Tersler ▸");
    final Label resExtras = new Label("—");
    final Button copyResultBtn = new Button("Kopyala");

    final TableView<MulStep> stepsTable = new TableView<>();
    final ObservableList<MulStep> stepRows = FXCollections.observableArrayList();
    final ObservableList<HistoryEntry> historyItems = FXCollections.observableArrayList();

    private final Random rng = new Random();
    private final PauseTransition copyFeedbackReset = new PauseTransition(Duration.seconds(1.5));

    // Log table cache so typing in GF(2^16) never rebuilds 65k entries per keystroke
    private GF2m cachedLogField;
    private int cachedGen = -1;
    private int[] cachedLog;

    int lastProd = -1;
    private int lastValidA = -1;
    private int lastValidB = -1;
    private boolean extrasExpanded = false;
    private boolean suppressRecompute = false;

    MultiplyView(
        ObjectProperty<GF2m> activeField,
        StringProperty varSymbol,
        Consumer<GF2m> fieldSetter
    ) {
        this.activeField = activeField;
        this.varSymbol = varSymbol;
        this.fieldSetter = fieldSetter;

        copyFeedbackReset.setOnFinished(e -> copyResultBtn.setText("Kopyala"));

        setTop(buildToolbar());
        setCenter(buildMainWorkspace());

        activeField.addListener((obs, oldV, newV) -> recompute(false));
        varSymbol.addListener((obs, oldV, newV) -> recompute(false));

        fieldA.textProperty().addListener((obs, oldV, newV) -> recompute(false));
        fieldB.textProperty().addListener((obs, oldV, newV) -> recompute(false));
        fieldA.setOnAction(e -> recompute(true));
        fieldB.setOnAction(e -> recompute(true));
        fieldA.focusedProperty().addListener((o, was, isNow) -> {
            if (!isNow) recordCurrentToHistory();
        });
        fieldB.focusedProperty().addListener((o, was, isNow) -> {
            if (!isNow) recordCurrentToHistory();
        });

        rebuildHistoryMenu();
        recompute(true);
    }

    private HBox buildToolbar() {
        Label heading = new Label("İki Elemanın Çarpımı");
        heading.getStyleClass().add("view-heading");

        MenuItem exWeek3 = new MenuItem("Hafta 3: GF(2³) (110) × (111)");
        exWeek3.setOnAction(e -> {
            fieldSetter.accept(GF2m.fromString("1 + x + x^3"));
            setInputs("0b110", "0b111");
        });

        MenuItem exAes = new MenuItem("AES GF(2⁸): 0x57 × 0x83");
        exAes.setOnAction(e -> {
            fieldSetter.accept(GF2m.fromString("0x11B"));
            setInputs("0x57", "0x83");
        });

        MenuItem exRand = new MenuItem("Aktif Cisimde Rastgele");
        exRand.setOnAction(e -> {
            GF2m gf = activeField.get();
            int bound = Math.max(1, gf.getOrder() - 1);
            int a = 1 + rng.nextInt(bound);
            int b = 1 + rng.nextInt(bound);
            setInputs(gf.formatHex(a), gf.formatHex(b));
        });

        quickMenu.getItems().setAll(exWeek3, exAes, exRand);

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        HBox bar = new HBox(10, heading, spacer, historyMenu, quickMenu);
        bar.setAlignment(Pos.CENTER_LEFT);
        bar.getStyleClass().add("section-bar");
        return bar;
    }

    private VBox buildMainWorkspace() {
        fieldA.getStyleClass().add("mono");
        fieldA.setPromptText("Örn: 0x57, 0b110, x^2 + x");
        fieldB.getStyleClass().add("mono");
        fieldB.setPromptText("Örn: 0x83, 0b111, x^2 + x + 1");

        previewA.getStyleClass().add("muted-text");
        previewB.getStyleClass().add("muted-text");

        VBox boxA = new VBox(4, labeledInput("1. Eleman (a)", fieldA), previewA);
        VBox boxB = new VBox(4, labeledInput("2. Eleman (b)", fieldB), previewB);
        HBox.setHgrow(boxA, Priority.ALWAYS);
        HBox.setHgrow(boxB, Priority.ALWAYS);

        swapBtn.getStyleClass().add("btn-secondary");
        swapBtn.setMinWidth(40);
        swapBtn.setOnAction(e -> {
            String tmp = fieldA.getText();
            suppressRecompute = true;
            fieldA.setText(fieldB.getText());
            suppressRecompute = false;
            fieldB.setText(tmp);
            recordCurrentToHistory();
        });
        VBox swapWrap = new VBox(swapBtn);
        swapWrap.setAlignment(Pos.CENTER);
        swapWrap.setPadding(new Insets(18, 0, 0, 0));

        HBox inputsRow = new HBox(12, boxA, swapWrap, boxB);
        inputsRow.setAlignment(Pos.TOP_LEFT);

        errorBanner.getStyleClass().add("status-err");
        errorBanner.setVisible(false);
        errorBanner.setManaged(false);
        errorBanner.setWrapText(true);

        // Calm Result Surface
        Label resTitle = new Label("Çarpım Sonucu (a · b)");
        resTitle.getStyleClass().add("section-title");

        resPoly.getStyleClass().add("hero-value");
        resPoly.setWrapText(true);

        copyResultBtn.getStyleClass().add("btn-secondary");
        copyResultBtn.setOnAction(e -> copyResult());

        Region resSpacer = new Region();
        HBox.setHgrow(resSpacer, Priority.ALWAYS);
        HBox resTop = new HBox(12, resTitle, resSpacer, copyResultBtn);
        resTop.setAlignment(Pos.CENTER_LEFT);

        resHex.getStyleClass().add("kv-val");
        resBin.getStyleClass().add("kv-val");
        resDec.getStyleClass().add("kv-val");
        HBox metricsRow = new HBox(24,
            metricPair("Hex", resHex),
            metricPair("Binary", resBin),
            metricPair("Ondalık", resDec)
        );
        metricsRow.setAlignment(Pos.CENTER_LEFT);

        resPowers.getStyleClass().add("kv-val");
        resPowers.setWrapText(true);

        extrasToggleBtn.getStyleClass().add("disclosure-btn");
        extrasToggleBtn.setOnAction(e -> toggleExtras());
        resExtras.getStyleClass().add("muted-text");
        resExtras.setWrapText(true);
        resExtras.setVisible(false);
        resExtras.setManaged(false);

        VBox resultPanel = new VBox(7, resTop, resPoly, metricsRow, resPowers, extrasToggleBtn, resExtras);
        resultPanel.getStyleClass().add("tonal-panel");

        // Full-width Shift-and-XOR trace table (unsortable: step order is fixed)
        Label stepsTitle = new Label("Adım Adım Shift-and-XOR İndirgeme İzleyici");
        stepsTitle.getStyleClass().add("section-title");

        TableColumn<MulStep, String> cStep = nonSortableCol("Adım", 60, 74, c -> c.step);
        TableColumn<MulStep, String> cBit = nonSortableCol("b[i]", 56, 72, c -> c.bitB);
        TableColumn<MulStep, String> cCurA = nonSortableCol("a(x)", 280, -1, c -> c.currentA);
        TableColumn<MulStep, String> cRed = nonSortableCol("mod P(x)", 86, 110, c -> c.reduced);
        TableColumn<MulStep, String> cAcc = nonSortableCol("Birikimli Sonuç", 280, -1, c -> c.accAfter);

        stepsTable.getColumns().setAll(List.of(cStep, cBit, cCurA, cRed, cAcc));
        stepsTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        stepsTable.setItems(stepRows);
        stepsTable.setPlaceholder(new Label("Geçerli a ve b değerleri girildiğinde işlem adımları görünür."));
        VBox.setVgrow(stepsTable, Priority.ALWAYS);

        VBox main = new VBox(14, inputsRow, errorBanner, resultPanel, stepsTitle, stepsTable);
        main.setPadding(new Insets(16, 20, 16, 20));
        return main;
    }

    private static TableColumn<MulStep, String> nonSortableCol(
        String title, double prefW, double maxW, java.util.function.Function<MulStep, String> getter
    ) {
        TableColumn<MulStep, String> col = new TableColumn<>(title);
        col.setSortable(false);
        col.setCellValueFactory(c -> new SimpleStringProperty(getter.apply(c.getValue())));
        col.setPrefWidth(prefW);
        if (maxW > 0) {
            col.setMaxWidth(maxW);
        }
        return col;
    }

    private static VBox labeledInput(String label, TextField tf) {
        Label l = new Label(label);
        l.getStyleClass().add("field-label");
        return new VBox(4, l, tf);
    }

    private static VBox metricPair(String key, Label val) {
        Label k = new Label(key);
        k.getStyleClass().add("kv-key");
        return new VBox(2, k, val);
    }

    private void toggleExtras() {
        extrasExpanded = !extrasExpanded;
        resExtras.setVisible(extrasExpanded);
        resExtras.setManaged(extrasExpanded);
        extrasToggleBtn.setText(extrasExpanded
            ? "Diğer: a ⊕ b ve Tersler ▾"
            : "Diğer: a ⊕ b ve Tersler ▸");
    }

    void setInputs(String aExpr, String bExpr) {
        suppressRecompute = true;
        fieldA.setText(aExpr);
        fieldB.setText(bExpr);
        suppressRecompute = false;
        recompute(true);
    }

    void setInputValue(int val, boolean asA) {
        String hex = activeField.get().formatHex(val);
        if (asA) {
            fieldA.setText(hex);
        } else {
            fieldB.setText(hex);
        }
        recordCurrentToHistory();
    }

    /**
     * When advancing from Step 1 with a new P(x), adapts inputs only if currently invalid
     * or out-of-range for the new field so the user never lands on stale error banners.
     */
    void ensureValidDefaultsForField(GF2m gf) {
        boolean aOk = isValidElementText(fieldA.getText(), gf);
        boolean bOk = isValidElementText(fieldB.getText(), gf);
        if (aOk && bOk) {
            return;
        }
        int m = gf.getDegree();
        String defA;
        String defB;
        if (m == 1) {
            defA = "1";
            defB = "1";
        } else if (gf.getPoly() == 0xB) {
            defA = "0b110";
            defB = "0b111";
        } else if (gf.getPoly() == 0x11B) {
            defA = "0x57";
            defB = "0x83";
        } else {
            defA = gf.formatHex(Math.min(2, gf.getOrder() - 1));
            defB = gf.formatHex(Math.min(3, gf.getOrder() - 1));
        }
        suppressRecompute = true;
        if (!aOk) fieldA.setText(defA);
        if (!bOk) fieldB.setText(defB);
        suppressRecompute = false;
        recompute(false);
    }

    private static boolean isValidElementText(String text, GF2m gf) {
        try {
            int val = GF2m.parse(text);
            gf.validateElement(val);
            return true;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    void recordCurrentToHistory() {
        if (lastProd < 0 || lastValidA < 0 || lastValidB < 0) {
            return;
        }
        GF2m gf = activeField.get();
        String label = String.format("GF(2^%d): %s × %s → %s",
            gf.getDegree(), gf.formatHex(lastValidA), gf.formatHex(lastValidB), gf.formatHex(lastProd));
        HistoryEntry entry = new HistoryEntry(gf.getPoly(), lastValidA, lastValidB, lastProd, label);
        historyItems.removeIf(h -> h.poly() == entry.poly() && h.a() == entry.a() && h.b() == entry.b());
        historyItems.add(0, entry);
        if (historyItems.size() > 25) {
            historyItems.remove(25, historyItems.size());
        }
        rebuildHistoryMenu();
    }

    void clearHistory() {
        historyItems.clear();
        rebuildHistoryMenu();
    }

    private void rebuildHistoryMenu() {
        historyMenu.setText("Geçmiş (" + historyItems.size() + ")");
        historyMenu.getItems().clear();
        if (historyItems.isEmpty()) {
            MenuItem empty = new MenuItem("Henüz kayıtlı işlem yok");
            empty.setDisable(true);
            historyMenu.getItems().add(empty);
            return;
        }
        for (HistoryEntry entry : historyItems) {
            MenuItem item = new MenuItem(entry.label());
            item.setOnAction(e -> {
                GF2m targetField = new GF2m(entry.poly());
                fieldSetter.accept(targetField);
                suppressRecompute = true;
                fieldA.setText(targetField.formatHex(entry.a()));
                fieldB.setText(targetField.formatHex(entry.b()));
                suppressRecompute = false;
                recompute(false);
            });
            historyMenu.getItems().add(item);
        }
        MenuItem clearItem = new MenuItem("Geçmişi Temizle");
        clearItem.setOnAction(e -> clearHistory());
        historyMenu.getItems().addAll(new SeparatorMenuItem(), clearItem);
    }

    private void recompute(boolean recordHistory) {
        if (suppressRecompute) {
            return;
        }
        GF2m gf = activeField.get();
        String var = varSymbol.get();

        StringBuilder errMsgs = new StringBuilder();
        Integer aVal = parseElementLive(fieldA, previewA, gf, var, errMsgs);
        Integer bVal = parseElementLive(fieldB, previewB, gf, var, errMsgs);

        if (aVal == null || bVal == null) {
            lastProd = -1;
            lastValidA = -1;
            lastValidB = -1;
            copyResultBtn.setDisable(true);
            errorBanner.setText(errMsgs.toString());
            errorBanner.setVisible(true);
            errorBanner.setManaged(true);

            resPoly.setText("—");
            resHex.setText("—");
            resBin.setText("—");
            resDec.setText("—");
            resPowers.setText("Geçerli bir değer bekleniyor");
            resExtras.setText("—");
            stepRows.clear();
            return;
        }

        errorBanner.setVisible(false);
        errorBanner.setManaged(false);
        copyResultBtn.setDisable(false);

        int prod = gf.multiply(aVal, bVal);
        lastProd = prod;
        lastValidA = aVal;
        lastValidB = bVal;

        resPoly.setText(gf.formatPoly(prod, var));
        resHex.setText(gf.formatHex(prod));
        resBin.setText(gf.formatBinary(prod));
        resDec.setText(Integer.toString(prod));

        if (gf.getDegree() <= 16 && aVal != 0 && bVal != 0) {
            ensureLogCache(gf);
            int mod = gf.getOrder() - 1;
            int sumExp = (cachedLog[aVal] + cachedLog[bVal]) % mod;
            resPowers.setText(String.format("Üreteç (%s):  g^%d · g^%d = g^%d (mod %d)",
                gf.formatPoly(cachedGen, var), cachedLog[aVal], cachedLog[bVal], sumExp, mod));
        } else if (aVal == 0 || bVal == 0) {
            resPowers.setText("Sıfır elemanı ile çarpım = 0");
        } else {
            resPowers.setText("m > 16 için ayrık logaritma tablosu atlandı");
        }

        int xorSum = gf.add(aVal, bVal);
        String invA = (aVal == 0) ? "yok" : gf.formatHex(gf.inverse(aVal));
        String invB = (bVal == 0) ? "yok" : gf.formatHex(gf.inverse(bVal));
        String invP = (prod == 0) ? "yok" : gf.formatHex(gf.inverse(prod));
        resExtras.setText(String.format("a ⊕ b = %s (%s)   |   a⁻¹ = %s   |   b⁻¹ = %s   |   (a·b)⁻¹ = %s",
            gf.formatHex(xorSum), gf.formatPoly(xorSum, var), invA, invB, invP));

        stepRows.setAll(computeSteps(gf, aVal, bVal, var));

        if (recordHistory) {
            recordCurrentToHistory();
        }
    }

    private void ensureLogCache(GF2m gf) {
        if (gf.equals(cachedLogField) && cachedLog != null) {
            return;
        }
        cachedGen = gf.findPrimitiveElement();
        cachedLog = gf.buildLogTable(cachedGen);
        cachedLogField = gf;
    }

    private static Integer parseElementLive(
        TextField tf, Label preview, GF2m gf, String var, StringBuilder errMsgs
    ) {
        try {
            int val = GF2m.parse(tf.getText());
            gf.validateElement(val);
            tf.getStyleClass().remove("input-error");
            preview.setText(gf.formatHex(val) + "  |  " + gf.formatPoly(val, var));
            return val;
        } catch (IllegalArgumentException e) {
            if (!tf.getStyleClass().contains("input-error")) {
                tf.getStyleClass().add("input-error");
            }
            preview.setText("Geçersiz değer");
            if (errMsgs.length() > 0) {
                errMsgs.append("  |  ");
            }
            errMsgs.append(e.getMessage());
            return null;
        }
    }

    /**
     * Pure deterministic Shift-and-XOR trace matching GF2m.multiply(a, b).
     */
    static List<MulStep> computeSteps(GF2m gf, int a, int b, String var) {
        List<MulStep> steps = new ArrayList<>();
        long la = a;
        long lb = b;
        long lp = gf.getPoly();
        int m = gf.getDegree();
        long highBit = 1L << m;
        long res = 0L;

        for (int i = 0; i < m; i++) {
            boolean bitOn = (lb & 1L) != 0L;
            String curAStr = gf.formatHex((int) la) + " (" + gf.formatPoly((int) la, var) + ")";
            if (bitOn) {
                res ^= la;
            }
            String accStr = gf.formatHex((int) res) + " (" + gf.formatPoly((int) res, var) + ")";

            long shifted = la << 1;
            boolean overflow = (shifted & highBit) != 0L;
            if (overflow) {
                shifted ^= lp;
            }
            String redStr = overflow ? "⊕ P" : "—";

            steps.add(new MulStep(
                Integer.toString(i),
                bitOn ? "1" : "0",
                curAStr,
                redStr,
                accStr
            ));
            la = shifted;
            lb >>>= 1;
        }
        return steps;
    }

    private void copyResult() {
        if (lastProd < 0) {
            return;
        }
        GF2m gf = activeField.get();
        String text = String.format("%s | %s | bin=%s | dec=%d",
            gf.formatPoly(lastProd, varSymbol.get()),
            gf.formatHex(lastProd),
            gf.formatBinary(lastProd),
            lastProd);
        ClipboardContent content = new ClipboardContent();
        content.putString(text);
        Clipboard.getSystemClipboard().setContent(content);

        copyResultBtn.setText("Kopyalandı ✓");
        copyFeedbackReset.playFromStart();
    }
}
