package gf2m.ui;

import gf2m.GF2m;
import javafx.animation.PauseTransition;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.StringProperty;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Control;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.MenuButton;
import javafx.scene.control.MenuItem;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Spinner;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.control.Tooltip;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.GridPane;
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
 * Requirement 3 view: Single-row matrix multiplication workbench synced with the top-bar P(x),
 * co-located result format toggle, pooled tooltips, DoS-bounded paste parser, and cell dot-product trace.
 */
final class MatrixView extends BorderPane {

    enum DisplayFormat {
        HEX("Hex"),
        POLY("Polinom"),
        DEC("Ondalık"),
        BIN("Bin");

        final String label;

        DisplayFormat(String label) {
            this.label = label;
        }
    }

    static final int MAX_DIM = 12;
    static final int MAX_PASTE_CHARS = 16_384;

    private final ObjectProperty<GF2m> activeField;
    private final StringProperty varSymbol;
    private final Consumer<GF2m> fieldSetter;

    final Spinner<Integer> rowsASpin = new Spinner<>(1, MAX_DIM, 2);
    final Spinner<Integer> colsASpin = new Spinner<>(1, MAX_DIM, 2);
    final Label rowsBStatic = new Label("2");
    final Spinner<Integer> colsBSpin = new Spinner<>(1, MAX_DIM, 2);

    final MenuButton presetsMenu = new MenuButton("Örnekler");
    final List<ToggleButton> formatButtons = new ArrayList<>();
    final Button copyResultBtn = new Button("Kopyala");

    private final GridPane gridA = new GridPane();
    private final GridPane gridB = new GridPane();
    private final GridPane gridC = new GridPane();

    final Label traceTitleLabel = new Label("Hücre İşlem Adımı");
    final Label traceFormulaLabel = new Label("Adımı görmek için sonuç hücresine tıklayın.");

    TextField[][] cellsA = new TextField[0][0];
    TextField[][] cellsB = new TextField[0][0];
    Label[][] cellsC = new Label[0][0];

    int[][] lastA;
    int[][] lastB;
    int[][] lastC;
    private DisplayFormat displayFormat = DisplayFormat.HEX;
    private boolean suppressRecompute = false;
    private int inspectedRow = -1;
    private int inspectedCol = -1;
    private final Random rng = new Random();
    private final PauseTransition copyFeedbackReset = new PauseTransition(Duration.seconds(1.5));

    MatrixView(ObjectProperty<GF2m> activeField, StringProperty varSymbol, Consumer<GF2m> fieldSetter) {
        this.activeField = activeField;
        this.varSymbol = varSymbol;
        this.fieldSetter = fieldSetter;

        copyFeedbackReset.setOnFinished(e -> copyResultBtn.setText("Kopyala"));

        setTop(buildToolbar());
        setCenter(buildMatrixArena());
        setBottom(buildTraceBar());

        activeField.addListener((obs, oldV, newV) -> recompute());
        varSymbol.addListener((obs, oldV, newV) -> {
            recompute();
        });

        loadDefault2x2();
    }

    private HBox buildToolbar() {
        Label heading = new Label("Matris Çarpımı");
        heading.getStyleClass().add("view-heading");

        configureSpinner(rowsASpin);
        configureSpinner(colsASpin);
        configureSpinner(colsBSpin);
        rowsBStatic.getStyleClass().add("kv-val");
        rowsBStatic.setMinWidth(20);
        rowsBStatic.setAlignment(Pos.CENTER);

        rowsASpin.valueProperty().addListener((o, a, b) -> rebuildMatricesPreserving());
        colsASpin.valueProperty().addListener((o, a, b) -> {
            rowsBStatic.setText(Integer.toString(b));
            rebuildMatricesPreserving();
        });
        colsBSpin.valueProperty().addListener((o, a, b) -> rebuildMatricesPreserving());

        Label dimA = new Label("A:");
        dimA.getStyleClass().add("field-label");
        dimA.setMinWidth(Region.USE_PREF_SIZE);
        Label xA = new Label("×");
        xA.getStyleClass().add("muted-text");
        Label dimB = new Label("B:");
        dimB.getStyleClass().add("field-label");
        dimB.setMinWidth(Region.USE_PREF_SIZE);
        Label xB = new Label("×");
        xB.getStyleClass().add("muted-text");

        initPresetsMenu();

        Button pasteBtn = new Button("Yapıştır");
        pasteBtn.getStyleClass().add("btn-secondary");
        pasteBtn.setOnAction(e -> openPasteDialog());

        copyResultBtn.getStyleClass().add("btn-secondary");
        copyResultBtn.setOnAction(e -> copyResult());

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        HBox bar = new HBox(10,
            heading,
            new Label("  "), dimA, rowsASpin, xA, colsASpin,
            new Label("  "), dimB, rowsBStatic, xB, colsBSpin,
            spacer,
            presetsMenu, pasteBtn, copyResultBtn
        );
        bar.setAlignment(Pos.CENTER_LEFT);
        bar.getStyleClass().add("section-bar");
        return bar;
    }

    private void initPresetsMenu() {
        MenuItem pAesWeek8 = new MenuItem("AES 4×4 MixColumns × Durum (Hafta 8)");
        pAesWeek8.setOnAction(e -> loadAesWeek8Preset());

        MenuItem pAesInv = new MenuItem("AES MixColumns × InvMixColumns = I");
        pAesInv.setOnAction(e -> loadAesIdentityPreset());

        MenuItem pAnubis = new MenuItem("Anubis 4×4 Hadamard (M × M = I, 0x11D)");
        pAnubis.setOnAction(e -> loadAnubisPreset());

        MenuItem pGf3 = new MenuItem("GF(2³) 2×2 Örnek (x^3 + x + 1)");
        pGf3.setOnAction(e -> {
            fieldSetter.accept(GF2m.fromString("x^3 + x + 1"));
            loadPresetData(
                new String[][] { { "x^2 + 1", "x" }, { "1", "x + 1" } },
                new String[][] { { "x", "1" }, { "x^2", "x + 1" } }
            );
        });

        MenuItem pIdentity = new MenuItem("Birim Matris (B = I)");
        pIdentity.setOnAction(e -> loadIdentityB());

        MenuItem pRandom = new MenuItem("Rastgele Doldur");
        pRandom.setOnAction(e -> fillRandom());

        MenuItem pClear = new MenuItem("Sıfırla (0)");
        pClear.setOnAction(e -> fillZeros());

        presetsMenu.getItems().setAll(pAesWeek8, pAesInv, pAnubis, pGf3, pIdentity, pRandom, pClear);
    }

    private HBox buildFormatSegment() {
        ToggleGroup group = new ToggleGroup();
        HBox box = new HBox(2);
        box.getStyleClass().add("segmented-group");
        box.setAlignment(Pos.CENTER_LEFT);
        box.setMinWidth(Region.USE_PREF_SIZE);
        formatButtons.clear();

        for (DisplayFormat fmt : DisplayFormat.values()) {
            ToggleButton btn = new ToggleButton(fmt.label);
            btn.getStyleClass().add("segmented-btn");
            btn.setMinWidth(Region.USE_PREF_SIZE);
            btn.setToggleGroup(group);
            if (fmt == displayFormat) {
                btn.setSelected(true);
            }
            btn.setOnAction(e -> {
                if (btn.isSelected()) {
                    displayFormat = fmt;
                    refreshResultFormat();
                    if (inspectedRow >= 0 && inspectedCol >= 0) {
                        inspectResultCell(inspectedRow, inspectedCol);
                    }
                } else {
                    btn.setSelected(true);
                }
            });
            formatButtons.add(btn);
            box.getChildren().add(btn);
        }
        return box;
    }

    private static void configureSpinner(Spinner<Integer> sp) {
        sp.setPrefWidth(62);
        sp.setEditable(false);
    }

    private ScrollPane buildMatrixArena() {
        gridA.setHgap(6);
        gridA.setVgap(6);
        gridB.setHgap(6);
        gridB.setVgap(6);
        gridC.setHgap(6);
        gridC.setVgap(6);

        VBox boxA = wrapMatrix("Matris A", gridA, null);
        VBox boxB = wrapMatrix("Matris B", gridB, null);
        VBox boxC = wrapMatrix("Sonuç C", gridC, buildFormatSegment());

        Label mulGlyph = new Label("×");
        mulGlyph.getStyleClass().add("matrix-op-glyph");
        mulGlyph.setMinWidth(Region.USE_PREF_SIZE);
        Label eqGlyph = new Label("=");
        eqGlyph.getStyleClass().add("matrix-op-glyph");
        eqGlyph.setMinWidth(Region.USE_PREF_SIZE);

        HBox eqRow = new HBox(16, boxA, mulGlyph, boxB, eqGlyph, boxC);
        eqRow.setAlignment(Pos.CENTER);

        Label hint = new Label("Giriş: 0x57, 0b101 veya x^2+1  ·  Adımı görmek için sonuç hücresine tıklayın");
        hint.getStyleClass().add("muted-text");

        VBox arena = new VBox(18, eqRow, hint);
        arena.setAlignment(Pos.CENTER);
        arena.setPadding(new Insets(24));

        ScrollPane scroll = new ScrollPane(arena);
        scroll.setFitToWidth(true);
        scroll.setFitToHeight(true);
        return scroll;
    }

    private static VBox wrapMatrix(String title, GridPane grid, HBox headerAccessory) {
        Label lbl = new Label(title);
        lbl.getStyleClass().add("section-title");

        HBox header = new HBox(10, lbl);
        header.setAlignment(Pos.CENTER);
        if (headerAccessory != null) {
            header.getChildren().add(headerAccessory);
        }

        VBox bracket = new VBox(grid);
        bracket.getStyleClass().add("matrix-bracket");
        bracket.setAlignment(Pos.CENTER);

        VBox wrap = new VBox(8, header, bracket);
        wrap.setAlignment(Pos.CENTER);
        return wrap;
    }

    private VBox buildTraceBar() {
        traceTitleLabel.getStyleClass().add("section-title");
        traceFormulaLabel.getStyleClass().add("kv-val");
        traceFormulaLabel.setWrapText(true);

        VBox bar = new VBox(4, traceTitleLabel, traceFormulaLabel);
        bar.getStyleClass().add("bottom-trace-bar");
        return bar;
    }

    private void loadDefault2x2() {
        loadPresetData(
            new String[][] { { "0x1", "0x2" }, { "0x3", "0x4" } },
            new String[][] { { "0x5", "0x6" }, { "0x7", "0x1" } }
        );
    }

    void loadAesWeek8Preset() {
        fieldSetter.accept(GF2m.fromString("x^8 + x^4 + x^3 + x + 1"));
        loadPresetData(
            new String[][] {
                { "0x02", "0x03", "0x01", "0x01" },
                { "0x01", "0x02", "0x03", "0x01" },
                { "0x01", "0x01", "0x02", "0x03" },
                { "0x03", "0x01", "0x01", "0x02" }
            },
            new String[][] {
                { "0x87", "0xF2", "0x4D", "0x97" },
                { "0x6E", "0x4C", "0x90", "0xEC" },
                { "0x46", "0xE7", "0x4A", "0xC3" },
                { "0xA6", "0x8C", "0xD8", "0x95" }
            }
        );
    }

    private void loadAesIdentityPreset() {
        fieldSetter.accept(GF2m.fromString("0x11B"));
        loadPresetData(
            new String[][] {
                { "0x02", "0x03", "0x01", "0x01" },
                { "0x01", "0x02", "0x03", "0x01" },
                { "0x01", "0x01", "0x02", "0x03" },
                { "0x03", "0x01", "0x01", "0x02" }
            },
            new String[][] {
                { "0x0E", "0x0B", "0x0D", "0x09" },
                { "0x09", "0x0E", "0x0B", "0x0D" },
                { "0x0D", "0x09", "0x0E", "0x0B" },
                { "0x0B", "0x0D", "0x09", "0x0E" }
            }
        );
    }

    private void loadAnubisPreset() {
        fieldSetter.accept(GF2m.fromString("x^8 + x^4 + x^3 + x^2 + 1"));
        String[][] h = {
            { "0x01", "0x02", "0x04", "0x06" },
            { "0x02", "0x01", "0x06", "0x04" },
            { "0x04", "0x06", "0x01", "0x02" },
            { "0x06", "0x04", "0x02", "0x01" }
        };
        loadPresetData(h, h);
    }

    void loadIdentityB() {
        int k = colsASpin.getValue();
        int c = colsBSpin.getValue();
        suppressRecompute = true;
        for (int i = 0; i < k; i++) {
            for (int j = 0; j < c; j++) {
                cellsB[i][j].setText(i == j ? "1" : "0");
            }
        }
        suppressRecompute = false;
        recompute();
    }

    void fillRandom() {
        GF2m gf = activeField.get();
        int mask = gf.getOrder() - 1;
        suppressRecompute = true;
        for (TextField[] row : cellsA) {
            for (TextField tf : row) tf.setText(gf.formatHex(rng.nextInt() & mask));
        }
        for (TextField[] row : cellsB) {
            for (TextField tf : row) tf.setText(gf.formatHex(rng.nextInt() & mask));
        }
        suppressRecompute = false;
        recompute();
    }

    void fillZeros() {
        suppressRecompute = true;
        for (TextField[] row : cellsA) {
            for (TextField tf : row) tf.setText("0");
        }
        for (TextField[] row : cellsB) {
            for (TextField tf : row) tf.setText("0");
        }
        suppressRecompute = false;
        recompute();
    }

    /**
     * When advancing from Step 1 with a new P(x), adapts only out-of-range/invalid cells
     * so the user lands on a clean, valid matrix computation for the chosen polynomial.
     */
    void ensureValidDefaultsForField(GF2m gf) {
        int order = gf.getOrder();
        boolean changed = false;
        suppressRecompute = true;
        for (int i = 0; i < cellsA.length; i++) {
            for (int j = 0; j < cellsA[i].length; j++) {
                if (!isValidCell(cellsA[i][j].getText(), gf)) {
                    int val = (order <= 2) ? ((i + j) % 2) : (((i * cellsA[i].length + j + 1) % (order - 1)) + 1);
                    cellsA[i][j].setText(gf.formatHex(val));
                    changed = true;
                }
            }
        }
        for (int i = 0; i < cellsB.length; i++) {
            for (int j = 0; j < cellsB[i].length; j++) {
                if (!isValidCell(cellsB[i][j].getText(), gf)) {
                    int val = (i == j) ? 1 : (order <= 2 ? 0 : (((i + j + 2) % (order - 1)) + 1));
                    cellsB[i][j].setText(gf.formatHex(val));
                    changed = true;
                }
            }
        }
        suppressRecompute = false;
        if (changed) {
            recompute();
        }
    }

    private static boolean isValidCell(String text, GF2m gf) {
        try {
            int val = GF2m.parse(text);
            gf.validateElement(val);
            return true;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    void loadPresetData(String[][] dataA, String[][] dataB) {
        suppressRecompute = true;
        rowsASpin.getValueFactory().setValue(dataA.length);
        colsASpin.getValueFactory().setValue(dataA[0].length);
        rowsBStatic.setText(Integer.toString(dataB.length));
        colsBSpin.getValueFactory().setValue(dataB[0].length);
        buildGrids(dataA.length, dataA[0].length, dataB[0].length, dataA, dataB);
        suppressRecompute = false;
        recompute();
    }

    private void rebuildMatricesPreserving() {
        if (suppressRecompute) {
            return;
        }
        int r = rowsASpin.getValue();
        int k = colsASpin.getValue();
        int c = colsBSpin.getValue();
        String[][] snapA = snapshotGrid(cellsA);
        String[][] snapB = snapshotGrid(cellsB);
        suppressRecompute = true;
        buildGrids(r, k, c, snapA, snapB);
        suppressRecompute = false;
        recompute();
    }

    private static String[][] snapshotGrid(TextField[][] grid) {
        String[][] copy = new String[grid.length][];
        for (int i = 0; i < grid.length; i++) {
            copy[i] = new String[grid[i].length];
            for (int j = 0; j < grid[i].length; j++) {
                copy[i][j] = grid[i][j].getText();
            }
        }
        return copy;
    }

    private void buildGrids(int r, int k, int c, String[][] prevA, String[][] prevB) {
        gridA.getChildren().clear();
        gridB.getChildren().clear();
        gridC.getChildren().clear();

        double cellW = (Math.max(Math.max(r, k), c) >= 4) ? 58 : 70;

        cellsA = new TextField[r][k];
        for (int i = 0; i < r; i++) {
            for (int j = 0; j < k; j++) {
                String val = (i < prevA.length && j < prevA[i].length) ? prevA[i][j] : "0";
                TextField tf = createMatrixInputCell(val, cellW);
                cellsA[i][j] = tf;
                gridA.add(tf, j, i);
            }
        }

        cellsB = new TextField[k][c];
        for (int i = 0; i < k; i++) {
            for (int j = 0; j < c; j++) {
                String val = (i < prevB.length && j < prevB[i].length) ? prevB[i][j] : (i == j ? "1" : "0");
                TextField tf = createMatrixInputCell(val, cellW);
                cellsB[i][j] = tf;
                gridB.add(tf, j, i);
            }
        }

        cellsC = new Label[r][c];
        for (int i = 0; i < r; i++) {
            for (int j = 0; j < c; j++) {
                final int rr = i;
                final int cc = j;
                Label lbl = new Label("—");
                lbl.getStyleClass().add("matrix-cell-result");
                lbl.setMinWidth(cellW);
                lbl.setPrefHeight(30);
                lbl.setOnMouseEntered(e -> inspectResultCell(rr, cc));
                lbl.setOnMouseClicked(e -> inspectResultCell(rr, cc));
                cellsC[i][j] = lbl;
                gridC.add(lbl, j, i);
            }
        }
        inspectedRow = -1;
        inspectedCol = -1;
    }

    private TextField createMatrixInputCell(String text, double width) {
        TextField tf = new TextField(text);
        tf.getStyleClass().add("matrix-cell");
        tf.setPrefWidth(width);
        tf.setPrefHeight(30);
        tf.textProperty().addListener((obs, oldV, newV) -> {
            if (!suppressRecompute) {
                recompute();
            }
        });
        return tf;
    }

    private void recompute() {
        if (cellsA.length == 0 || cellsB.length == 0) {
            return;
        }
        GF2m gf = activeField.get();
        int[][] parsedA = parseGrid(cellsA, gf);
        int[][] parsedB = parseGrid(cellsB, gf);
        if (parsedA == null || parsedB == null) {
            lastC = null;
            copyResultBtn.setDisable(true);
            clearResultCells("!");
            traceTitleLabel.setText("Hücre Doğrulama Hatası");
            traceFormulaLabel.setText("Kırmızı işaretli hücre(ler) aktif GF(2^" + gf.getDegree()
                + ") aralığı [0, " + (gf.getOrder() - 1) + "] dışında veya geçersiz.");
            return;
        }

        lastA = parsedA;
        lastB = parsedB;
        lastC = gf.multiplyMatrices(parsedA, parsedB);
        copyResultBtn.setDisable(false);
        refreshResultFormat();

        if (inspectedRow >= 0 && inspectedRow < lastC.length && inspectedCol >= 0 && inspectedCol < lastC[0].length) {
            inspectResultCell(inspectedRow, inspectedCol);
        } else {
            inspectResultCell(0, 0);
        }
    }

    private int[][] parseGrid(TextField[][] grid, GF2m gf) {
        int rows = grid.length;
        int cols = grid[0].length;
        int[][] mat = new int[rows][cols];
        boolean allValid = true;
        String var = varSymbol.get();

        for (int i = 0; i < rows; i++) {
            for (int j = 0; j < cols; j++) {
                TextField tf = grid[i][j];
                try {
                    int val = GF2m.parse(tf.getText());
                    gf.validateElement(val);
                    mat[i][j] = val;
                    tf.getStyleClass().remove("matrix-cell-error");
                    setTooltipText(tf, gf.formatHex(val) + " = " + gf.formatPoly(val, var));
                } catch (IllegalArgumentException e) {
                    allValid = false;
                    if (!tf.getStyleClass().contains("matrix-cell-error")) {
                        tf.getStyleClass().add("matrix-cell-error");
                    }
                    setTooltipText(tf, "Hata: " + e.getMessage());
                }
            }
        }
        return allValid ? mat : null;
    }

    private void refreshResultFormat() {
        if (lastC == null) {
            return;
        }
        GF2m gf = activeField.get();
        String var = varSymbol.get();
        double minW = (displayFormat == DisplayFormat.POLY || displayFormat == DisplayFormat.BIN) ? 108 : 66;
        for (int i = 0; i < lastC.length; i++) {
            for (int j = 0; j < lastC[0].length; j++) {
                Label lbl = cellsC[i][j];
                lbl.setText(formatValue(gf, lastC[i][j], var));
                lbl.setMinWidth(minW);
                setTooltipText(lbl,
                    "Hex: " + gf.formatHex(lastC[i][j])
                        + "\nPolinom: " + gf.formatPoly(lastC[i][j], var)
                        + "\nBin: " + gf.formatBinary(lastC[i][j]));
            }
        }
    }

    private static void setTooltipText(Control node, String text) {
        Tooltip tt = node.getTooltip();
        if (tt == null) {
            tt = new Tooltip(text);
            node.setTooltip(tt);
        } else {
            tt.setText(text);
        }
    }

    private String formatValue(GF2m gf, int val, String var) {
        return switch (displayFormat) {
            case HEX -> gf.formatHex(val);
            case POLY -> gf.formatPoly(val, var);
            case DEC -> Integer.toString(val);
            case BIN -> gf.formatBinary(val);
        };
    }

    private void clearResultCells(String placeholder) {
        clearHighlights();
        for (Label[] row : cellsC) {
            for (Label lbl : row) {
                lbl.setText(placeholder);
                lbl.setTooltip(null);
            }
        }
    }

    void inspectResultCell(int r, int c) {
        if (lastC == null || r < 0 || r >= lastC.length || c < 0 || c >= lastC[0].length) {
            return;
        }
        GF2m gf = activeField.get();
        inspectedRow = r;
        inspectedCol = c;
        clearHighlights();

        for (int k = 0; k < cellsA[r].length; k++) {
            cellsA[r][k].getStyleClass().add("matrix-cell-highlight");
        }
        for (int k = 0; k < cellsB.length; k++) {
            cellsB[k][c].getStyleClass().add("matrix-cell-highlight");
        }
        cellsC[r][c].getStyleClass().add("matrix-cell-active");

        String var = varSymbol.get();
        StringBuilder terms = new StringBuilder();
        StringBuilder partialProducts = new StringBuilder();
        for (int k = 0; k < lastA[r].length; k++) {
            int aik = lastA[r][k];
            int bkj = lastB[k][c];
            int p = gf.multiply(aik, bkj);
            if (k > 0) {
                terms.append(" ⊕ ");
                partialProducts.append(" ⊕ ");
            }
            terms.append("(").append(gf.formatHex(aik)).append("·").append(gf.formatHex(bkj)).append(")");
            partialProducts.append(gf.formatHex(p));
        }

        int res = lastC[r][c];
        traceTitleLabel.setText("C[" + (r + 1) + "," + (c + 1) + "] Hesaplama Adımı");
        traceFormulaLabel.setText(String.format("C[%d,%d] = %s = %s = %s (%s)",
            r + 1, c + 1, terms, partialProducts, gf.formatHex(res), gf.formatPoly(res, var)));
    }

    private void clearHighlights() {
        for (TextField[] row : cellsA) {
            for (TextField tf : row) tf.getStyleClass().remove("matrix-cell-highlight");
        }
        for (TextField[] row : cellsB) {
            for (TextField tf : row) tf.getStyleClass().remove("matrix-cell-highlight");
        }
        for (Label[] row : cellsC) {
            for (Label lbl : row) lbl.getStyleClass().remove("matrix-cell-active");
        }
    }

    private void openPasteDialog() {
        Dialog<ButtonType> dialog = new Dialog<>();
        dialog.setTitle("Metinden Matris Yapıştır");
        dialog.setHeaderText("Satırları ';' veya yeni satır ile, hücreleri ',' veya boşlukla ayırın.");
        dialog.getDialogPane().getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);

        TextArea areaA = new TextArea("0x02, 0x03\n0x01, 0x02");
        areaA.getStyleClass().add("mono");
        areaA.setPrefRowCount(4);

        TextArea areaB = new TextArea("0x57, 0x83\n0x13, 0x45");
        areaB.getStyleClass().add("mono");
        areaB.setPrefRowCount(4);

        VBox box = new VBox(8, new Label("Matris A:"), areaA, new Label("Matris B:"), areaB);
        box.setPrefWidth(420);
        dialog.getDialogPane().setContent(box);

        if (getScene() != null) {
            dialog.getDialogPane().getStylesheets().setAll(getScene().getStylesheets());
        }

        dialog.showAndWait().ifPresent(bt -> {
            if (bt == ButtonType.OK) {
                try {
                    String[][] rawA = parseTextBlock(areaA.getText());
                    String[][] rawB = parseTextBlock(areaB.getText());
                    if (rawA[0].length != rawB.length) {
                        traceTitleLabel.setText("Boyut Uyumsuzluğu");
                        traceFormulaLabel.setText("A sütun sayısı (" + rawA[0].length
                            + ") ile B satır sayısı (" + rawB.length + ") eşit olmalıdır.");
                        return;
                    }
                    loadPresetData(rawA, rawB);
                } catch (IllegalArgumentException ex) {
                    traceTitleLabel.setText("Ayrıştırma Hatası");
                    traceFormulaLabel.setText(ex.getMessage());
                }
            }
        });
    }

    /**
     * Bounded parser supporting comma-separated cells, whitespace-separated cells,
     * and 1-column spaced polynomial vectors ("x^2 + 1\nx + 1").
     */
    static String[][] parseTextBlock(String text) {
        if (text == null || text.isBlank()) {
            throw new IllegalArgumentException("Matris metni boş olamaz");
        }
        if (text.length() > MAX_PASTE_CHARS) {
            throw new IllegalArgumentException("Yapıştırılan metin çok uzun (en fazla " + MAX_PASTE_CHARS + " karakter)");
        }
        String normalized = text.trim().replace("\r\n", "\n").replace('\n', ';');
        String[] rawRows = normalized.split(";");
        List<String[]> rows = new ArrayList<>();
        int cols = -1;
        for (String r : rawRows) {
            String rowText = r.trim();
            if (rowText.isEmpty()) {
                continue;
            }
            if (rows.size() >= MAX_DIM) {
                throw new IllegalArgumentException("Görsel matris en fazla " + MAX_DIM + " satır destekler");
            }
            String[] cells = splitPasteRow(rowText, cols);
            if (cells.length > MAX_DIM) {
                throw new IllegalArgumentException("Görsel matris en fazla " + MAX_DIM + " sütun destekler");
            }
            if (cols == -1) {
                cols = cells.length;
            } else if (cells.length != cols) {
                throw new IllegalArgumentException("Satır sütun sayıları eşit değil");
            }
            rows.add(cells);
        }
        if (rows.isEmpty()) {
            throw new IllegalArgumentException("En az 1 satır girin");
        }
        return rows.toArray(new String[0][]);
    }

    private static String[] splitPasteRow(String rowText, int expectedCols) {
        if (rowText.contains(",")) {
            String[] parts = rowText.split(",", -1);
            for (int j = 0; j < parts.length; j++) {
                parts[j] = parts[j].trim();
                if (parts[j].isEmpty()) {
                    throw new IllegalArgumentException("Boş hücre var");
                }
            }
            return parts;
        }
        if (expectedCols == 1) {
            return new String[] { rowText };
        }
        if ((expectedCols == -1) && (rowText.contains("+") || rowText.contains("^"))) {
            try {
                GF2m.parse(rowText);
                return new String[] { rowText };
            } catch (IllegalArgumentException ignored) {
                // Multi-column whitespace-separated row
            }
        }
        String[] parts = rowText.split("\\s+");
        for (int j = 0; j < parts.length; j++) {
            parts[j] = parts[j].trim();
        }
        return parts;
    }

    private void copyResult() {
        if (lastC == null) {
            return;
        }
        GF2m gf = activeField.get();
        String var = varSymbol.get();
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < lastC.length; i++) {
            for (int j = 0; j < lastC[i].length; j++) {
                if (j > 0) sb.append(", ");
                sb.append(formatValue(gf, lastC[i][j], var));
            }
            sb.append('\n');
        }
        ClipboardContent content = new ClipboardContent();
        content.putString(sb.toString());
        Clipboard.getSystemClipboard().setContent(content);

        copyResultBtn.setText("Kopyalandı ✓");
        copyFeedbackReset.playFromStart();
    }
}
