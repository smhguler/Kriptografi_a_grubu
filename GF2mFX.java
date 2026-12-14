import javafx.application.Application;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.stage.Stage;

import java.util.ArrayList;
import java.util.List;

/**
 * GF(2^m) sonlu cisim uygulamasi, JavaFX arayuzu.
 * Matematik islemleri GF2mApp sinifindan gelir (ayni klasorde).
 *
 * Derleme / calistirma icin: calistir.ps1
 */
public class GF2mFX extends Application {

    private long f;                       // aktif indirgenemez polinom
    private int m;

    // ust bolum
    private final Label fieldTitle = new Label();
    private final Label fieldPoly = new Label();
    private final Label polyError = new Label();
    private final TextField mInput = new TextField("4");
    private final TextField polyInput = new TextField("x^4+x+1");
    private final Hyperlink whyLink = new Hyperlink("Neden indirgenebilir olduğunu göster");
    private long rejected;               // reddedilen son polinom

    // sayfalar
    private final BorderPane content = new BorderPane();
    private final ToggleGroup nav = new ToggleGroup();
    private Runnable refreshCurrent = () -> {};

    public static void main(String[] args) {
        launch(args);
    }

    // =====================================================================
    //  Bicimlendirme
    // =====================================================================

    private static final String SUP = "⁰¹²³⁴⁵⁶⁷⁸⁹";

    static String sup(long n) {
        StringBuilder sb = new StringBuilder();
        for (char c : Long.toString(n).toCharArray()) sb.append(SUP.charAt(c - '0'));
        return sb.toString();
    }

    /** x^(2^k) yazimi: x¹⁶ gibi */
    static String xPow2(int k) {
        return "x" + (k == 0 ? "" : sup(1L << k));
    }

    /** x^4+x+1 gibi giris bicimi */
    static String asInput(long a) {
        return GF2mApp.toPoly(a).replace(" ", "");
    }

    /** x³ + x + 1 bicimi */
    static String pretty(long a) {
        if (a == 0) return "0";
        StringBuilder sb = new StringBuilder();
        for (int i = GF2mApp.deg(a); i >= 0; i--) {
            if (((a >>> i) & 1) == 0) continue;
            if (sb.length() > 0) sb.append(" + ");
            sb.append(i == 0 ? "1" : i == 1 ? "x" : "x" + sup(i));
        }
        return sb.toString();
    }

    static String hex(long a) {
        return Long.toHexString(a).toUpperCase();
    }

    /** Bitleri yazmac gibi kare hucreler olarak cizer; en soldaki en yuksek derece. */
    static HBox bitCells(long v, int width, boolean large) {
        HBox box = new HBox(large ? 4 : 3);
        box.setAlignment(Pos.CENTER_LEFT);
        for (int i = width - 1; i >= 0; i--) {
            boolean on = ((v >>> i) & 1) != 0;
            Label cell = new Label(on ? "1" : "0");
            cell.getStyleClass().addAll("bit", on ? "bit-on" : "bit-off");
            if (large) cell.getStyleClass().add("bit-large");
            cell.setTooltip(new Tooltip("x" + (i == 0 ? "⁰" : sup(i)) + " katsayisi: " + (on ? 1 : 0)));
            box.getChildren().add(cell);
        }
        return box;
    }

    // =====================================================================
    //  Uygulama iskeleti
    // =====================================================================

    @Override
    public void start(Stage stage) {
        BorderPane root = new BorderPane();
        root.getStyleClass().add("root-pane");
        root.setTop(buildHeader());
        root.setCenter(content);
        content.getStyleClass().add("content");

        Scene scene = new Scene(root, 1240, 820);
        // IDE'den calistirilirken gf2m.css cikti klasorune kopyalanmamis olabilir; o zaman stilsiz ac.
        java.net.URL css = GF2mFX.class.getResource("gf2m.css");
        if (css != null) scene.getStylesheets().add(css.toExternalForm());
        else System.err.println("Uyari: gf2m.css bulunamadi, arayuz stilsiz acildi.");
        stage.setTitle("GF(2^m) Sonlu Cisim");
        stage.setMinWidth(980);
        stage.setMinHeight(640);
        stage.setScene(scene);

        applyField(mInput.getText(), polyInput.getText());
        ((ToggleButton) nav.getToggles().get(0)).setSelected(true);
        stage.show();
    }

    private Node buildHeader() {
        fieldTitle.getStyleClass().add("field-title");
        fieldPoly.getStyleClass().add("field-poly");

        VBox ident = new VBox(2, fieldTitle, fieldPoly);

        mInput.getStyleClass().add("poly-input");
        mInput.setPrefColumnCount(3);
        mInput.setPromptText("4");
        polyInput.getStyleClass().add("poly-input");
        polyInput.setPrefColumnCount(18);
        polyInput.setPromptText("x^4+x+1, 0x13 veya 19");
        Button apply = new Button("Cismi kur");
        apply.getStyleClass().add("primary");
        apply.setDefaultButton(false);
        Runnable run = () -> applyField(mInput.getText(), polyInput.getText());
        apply.setOnAction(e -> run.run());
        polyInput.setOnAction(e -> run.run());
        mInput.setOnAction(e -> run.run());
        // kullanici yazmaya baslayinca kirmizi cerceveyi kaldir
        mInput.textProperty().addListener((o, a, b) -> mInput.getStyleClass().remove("input-error"));
        polyInput.textProperty().addListener((o, a, b) -> polyInput.getStyleClass().remove("input-error"));

        Label mLabel = new Label("m");
        mLabel.getStyleClass().add("input-label");
        mLabel.setLabelFor(mInput);
        Label inLabel = new Label("İndirgenemez polinom f(x), derecesi m");
        inLabel.getStyleClass().add("input-label");
        inLabel.setLabelFor(polyInput);
        polyError.getStyleClass().add("error-text");
        polyError.setWrapText(true);
        polyError.setMaxWidth(460);
        whyLink.getStyleClass().add("why-link");
        whyLink.setVisible(false);
        whyLink.setManaged(false);
        whyLink.setOnAction(e -> openRabinFor(rejected));
        HBox fields = new HBox(8,
                new VBox(6, mLabel, mInput),
                new VBox(6, inLabel, polyInput),
                apply);
        fields.setAlignment(Pos.BOTTOM_LEFT);
        VBox input = new VBox(6, fields, polyError, whyLink);

        Region grow = new Region();
        HBox.setHgrow(grow, Priority.ALWAYS);
        HBox top = new HBox(24, ident, grow, input);
        top.getStyleClass().add("header");
        top.setAlignment(Pos.TOP_LEFT);

        HBox tabs = new HBox(4,
                navButton("Elemanlar", this::showElements),
                navButton("Çarpım", this::showMultiply),
                navButton("Matris çarpımı", this::showMatrix),
                navButton("İndirgenemezlik (Rabin)", this::showRabin));
        tabs.getStyleClass().add("nav");

        VBox header = new VBox(top, tabs);
        header.getStyleClass().add("header-wrap");
        return header;
    }

    private ToggleButton navButton(String text, Runnable show) {
        ToggleButton b = new ToggleButton(text);
        b.getStyleClass().add("nav-button");
        b.setToggleGroup(nav);
        b.selectedProperty().addListener((o, was, now) -> {
            if (now) {
                refreshCurrent = show;
                show.run();
            }
        });
        // secili sekmeye tekrar tiklaninca secim kalkmasin
        b.addEventFilter(javafx.scene.input.MouseEvent.MOUSE_PRESSED, e -> {
            if (b.isSelected()) e.consume();
        });
        return b;
    }

    /** Girdi hatasi; hangi kutunun kirmizi cerceve alacagini da tasir. */
    private static class FieldError extends IllegalArgumentException {
        private static final long serialVersionUID = 1L;
        final transient TextField where;
        FieldError(TextField where, String msg) {
            super(msg);
            this.where = where;
        }
    }

    private void applyField(String mText, String polyText) {
        whyLink.setVisible(false);
        whyLink.setManaged(false);
        mInput.getStyleClass().remove("input-error");
        polyInput.getStyleClass().remove("input-error");
        try {
            // --- m kontrolu ---
            String ms = mText.trim();
            if (ms.isEmpty()) throw new FieldError(mInput, "m değerini gir (örneğin 4).");
            int mm;
            try {
                mm = Integer.parseInt(ms);
            } catch (NumberFormatException ex) {
                throw new FieldError(mInput, "m pozitif bir tam sayı olmalı, \"" + ms + "\" geçerli değil.");
            }
            if (mm < 1 || mm > 62) throw new FieldError(mInput, "m, 1 ile 62 arasında olmalı (girilen: " + mm + ").");

            // --- polinom kontrolu ---
            if (polyText.trim().isEmpty()) throw new FieldError(polyInput, "İndirgenemez polinomu gir (örneğin x^4+x+1).");
            long p;
            try {
                p = GF2mApp.parse(polyText);
            } catch (IllegalArgumentException ex) {
                throw new FieldError(polyInput, ex.getMessage());
            }
            int d = GF2mApp.deg(p);
            if (d < 1) throw new FieldError(polyInput, "Polinom sabit olamaz (" + pretty(p) + "); en az x içermeli.");

            // --- m ile polinomun derecesi uyusuyor mu ---
            if (d != mm) {
                throw new FieldError(polyInput, "Uyuşmazlık: m = " + mm + " ama f(x) = " + pretty(p)
                        + " polinomunun derecesi " + d + ". GF(2" + sup(mm) + ") için " + mm
                        + ". dereceden bir polinom gir ya da m'yi " + d + " yap."
                        + GF2mApp.binaryHint(polyText));
            }

            // --- indirgenemezlik ---
            if (!GF2mApp.isIrreducible(p)) {
                rejected = p;
                whyLink.setVisible(true);
                whyLink.setManaged(true);
                throw new FieldError(polyInput, pretty(p) + " indirgenebilir, cisim kurmak için kullanılamaz.");
            }
            f = p;
            m = d;
            rabinIn.setText(asInput(f));
            polyError.setText("");
            fieldTitle.setText("GF(2" + sup(m) + ")");
            fieldPoly.setText("f(x) = " + pretty(f));
            refreshCurrent.run();
        } catch (FieldError ex) {
            polyError.setText(ex.getMessage());
            if (!ex.where.getStyleClass().contains("input-error")) ex.where.getStyleClass().add("input-error");
        }
    }

    // =====================================================================
    //  1) Elemanlar
    // =====================================================================

    record Row(int value, int log) {}

    private void showElements() {
        if (m > 12) {
            content.setCenter(emptyState("2" + sup(m) + " eleman tek tabloda gösterilemeyecek kadar çok.",
                    "Tabloyu görmek için derecesi 12 veya daha küçük bir polinom gir."));
            return;
        }
        int size = 1 << m;
        int[] log = new int[size];
        java.util.Arrays.fill(log, -1);
        List<Long> powers = new ArrayList<>();
        // f = x ise x mod f = 0 olur ve kuvvetler hic 1'e donmez; 0'da da dur.
        long cur = 1;
        do {
            log[(int) cur] = powers.size();
            powers.add(cur);
            cur = GF2mApp.multiply(cur, 2, f);
        } while (cur != 1 && cur != 0 && powers.size() < size);
        boolean xIsZero = cur == 0;

        // --- eleman tablosu ---
        TableView<Row> table = new TableView<>();
        table.getStyleClass().add("element-table");
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY);

        TableColumn<Row, Row> cHex = col("Hex", 70, r -> new Label(hex(r.value())), "mono");
        TableColumn<Row, Row> cDec = col("Dec", 60, r -> new Label(Integer.toString(r.value())), "mono");
        TableColumn<Row, Row> cBit = col("Bitler", 40 + 26 * m, r -> bitCells(r.value(), m, false), null);
        TableColumn<Row, Row> cPoly = col("Polinom", 220, r -> new Label(pretty(r.value())), "math");
        TableColumn<Row, Row> cLog = col("Üs", 80, r -> new Label(
                r.value() == 0 ? "—" : r.log() >= 0 ? "x" + (r.log() == 0 ? "⁰" : sup(r.log())) : "yok"), "math");
        table.getColumns().addAll(List.of(cHex, cDec, cBit, cPoly, cLog));

        for (int v = 0; v < size; v++) table.getItems().add(new Row(v, log[v]));
        table.setRowFactory(tv -> new TableRow<>() {
            @Override
            protected void updateItem(Row r, boolean empty) {
                super.updateItem(r, empty);
                getStyleClass().remove("group-end");
                if (!empty && r != null && m >= 3 && (r.value() + 1) % 4 == 0 && r.value() + 1 < size) {
                    getStyleClass().add("group-end");
                }
            }
        });

        VBox left = new VBox(10, sectionTitle("Elemanlar, değer sırasıyla",
                size + " eleman. Bitlerde en soldaki hücre en yüksek derecenin katsayısı."), table);
        VBox.setVgrow(table, Priority.ALWAYS);
        HBox.setHgrow(left, Priority.ALWAYS);

        // --- kuvvetler listesi ---
        GridPane grid = new GridPane();
        grid.getStyleClass().add("power-grid");
        grid.setHgap(14);
        grid.setVgap(6);
        for (int i = 0; i < powers.size(); i++) {
            long e = powers.get(i);
            Label lhs = new Label("x" + (i == 0 ? "⁰" : sup(i)));
            lhs.getStyleClass().addAll("math", "power-lhs");
            Label rhs = new Label(pretty(e));
            rhs.getStyleClass().add("math");
            Label hx = new Label(hex(e));
            hx.getStyleClass().addAll("mono", "muted");
            grid.addRow(i, lhs, new Label("="), rhs, hx);
        }
        Label close = new Label(xIsZero
                ? "x" + sup(powers.size()) + " = 0, kuvvetler buradan sonra hep 0."
                : "x" + sup(powers.size()) + " = 1, döngü başa döner.");
        close.getStyleClass().add("muted");
        grid.add(close, 0, powers.size(), 4, 1);

        String rule = "x" + sup(m) + " = " + pretty(f ^ (1L << m));
        boolean prim = powers.size() == size - 1;
        String note = xIsZero
                ? "f(x) = x olduğu için x ≡ 0 (mod f). Cisim GF(2) = {0, 1} olur; x burada sıfır "
                  + "elemanıdır, bu yüzden kuvvetleriyle eleman üretilemez."
                : prim
                ? "Her adımda x ile çarpılır, " + rule + " kuralıyla indirgenir. "
                  + "x primitif olduğu için sıfır dışındaki " + (size - 1) + " elemanın hepsi çıkar."
                : "x'in mertebesi " + powers.size() + ". Kuvvetleri yalnızca " + powers.size()
                  + " elemanı üretir; tabloda üssü \"yok\" görünenler x'in kuvveti değil.";

        ScrollPane sp = new ScrollPane(grid);
        sp.setFitToWidth(true);
        sp.getStyleClass().add("plain-scroll");
        VBox right = new VBox(10, sectionTitle("x'in kuvvetleri", note), sp);
        right.getStyleClass().add("side-panel");
        right.setPrefWidth(400);
        right.setMinWidth(340);
        VBox.setVgrow(sp, Priority.ALWAYS);

        HBox page = new HBox(28, left, right);
        page.getStyleClass().add("page");
        content.setCenter(page);
    }

    private static TableColumn<Row, Row> col(String title, double width,
                                             java.util.function.Function<Row, Node> render, String style) {
        TableColumn<Row, Row> c = new TableColumn<>(title);
        c.setPrefWidth(width);
        c.setSortable(false);
        c.setReorderable(false);
        c.setCellValueFactory(d -> new ReadOnlyObjectWrapper<>(d.getValue()));
        c.setCellFactory(tc -> new TableCell<>() {
            @Override
            protected void updateItem(Row r, boolean empty) {
                super.updateItem(r, empty);
                if (empty || r == null) {
                    setGraphic(null);
                } else {
                    Node n = render.apply(r);
                    if (style != null) n.getStyleClass().add(style);
                    setGraphic(n);
                }
                setText(null);
            }
        });
        return c;
    }

    // =====================================================================
    //  2) Carpim
    // =====================================================================

    private final TextField aIn = new TextField("x^3+x+1");
    private final TextField bIn = new TextField("x^2+1");

    private void showMultiply() {
        Label aPrev = new Label(), bPrev = new Label();
        VBox aBox = operandInput("a", aIn, aPrev);
        VBox bBox = operandInput("b", bIn, bPrev);

        Button go = new Button("Çarp");
        go.getStyleClass().add("primary");
        Label err = new Label();
        err.getStyleClass().add("error-text");

        VBox result = new VBox(18);
        result.getStyleClass().add("result-area");

        Runnable compute = () -> {
            err.setText("");
            result.getChildren().clear();
            try {
                long a = element(aIn.getText(), "a");
                long b = element(bIn.getText(), "b");
                result.getChildren().setAll(multiplyResult(a, b));
            } catch (IllegalArgumentException ex) {
                err.setText(ex.getMessage());
                result.getChildren().setAll(emptyState("Sonuç burada görünecek.",
                        "Hatalı girdiyi düzeltip tekrar \"Çarp\"a bas."));
            }
        };
        go.setOnAction(e -> compute.run());
        aIn.setOnAction(e -> compute.run());
        bIn.setOnAction(e -> compute.run());
        livePreview(aIn, aPrev);
        livePreview(bIn, bPrev);

        Label times = new Label("×");
        times.getStyleClass().add("op-sign");
        HBox inputs = new HBox(16, aBox, times, bBox, go);
        inputs.setAlignment(Pos.BOTTOM_LEFT);

        ScrollPane sp = new ScrollPane(result);
        sp.setFitToWidth(true);
        sp.getStyleClass().add("plain-scroll");
        VBox page = new VBox(18,
                sectionTitle("İki elemanın çarpımı",
                        "Elemanı polinom (x^3+x+1), onaltılık (0xB), ikilik (0b1011) ya da onluk (11) olarak yaz."),
                inputs, err, sp);
        VBox.setVgrow(sp, Priority.ALWAYS);
        page.getStyleClass().add("page");
        content.setCenter(page);
        compute.run();
    }

    private VBox operandInput(String name, TextField field, Label preview) {
        Label l = new Label(name);
        l.getStyleClass().addAll("input-label", "math");
        l.setLabelFor(field);
        addStyle(field, "operand-input");
        field.setPrefColumnCount(16);
        preview.getStyleClass().addAll("preview", "math");
        return new VBox(6, l, field, preview);
    }

    private void livePreview(TextField field, Label preview) {
        Runnable upd = () -> {
            try {
                long v = GF2mApp.parse(field.getText());
                preview.setText(pretty(v) + "   (" + hex(v) + ")");
                preview.getStyleClass().remove("preview-bad");
            } catch (IllegalArgumentException ex) {
                preview.setText("okunamadı");
                if (!preview.getStyleClass().contains("preview-bad")) preview.getStyleClass().add("preview-bad");
            }
        };
        // Sekme her acildiginda bu metot yeniden cagrilir; eski dinleyiciyi kaldir ki birikmesin.
        Object old = field.getProperties().get("livePreview");
        if (old instanceof javafx.beans.InvalidationListener l) field.textProperty().removeListener(l);
        javafx.beans.InvalidationListener listener = o -> upd.run();
        field.getProperties().put("livePreview", listener);
        field.textProperty().addListener(listener);
        upd.run();
    }

    /** Ayni stil sinifini tekrar tekrar eklemez (sekmeler her acilista yeniden kurulur). */
    private static void addStyle(Node n, String cls) {
        if (!n.getStyleClass().contains(cls)) n.getStyleClass().add(cls);
    }

    private long element(String text, String name) {
        long v = GF2mApp.parse(text);
        if (GF2mApp.deg(v) >= m) {
            throw new IllegalArgumentException(name + " = " + pretty(v) + " bu cismin elemanı değil. "
                    + "GF(2" + sup(m) + ") elemanlarının derecesi " + (m - 1) + " veya daha küçük olmalı."
                    + GF2mApp.binaryHint(text));
        }
        return v;
    }

    private List<Node> multiplyResult(long a, long b) {
        long c = GF2mApp.multiply(a, b, f);
        List<Node> out = new ArrayList<>();

        // buyuk sonuc satiri
        Label eq = new Label("(" + pretty(a) + ") · (" + pretty(b) + ") = " + pretty(c));
        eq.getStyleClass().addAll("math", "equation");
        eq.setWrapText(true);

        GridPane forms = new GridPane();
        forms.getStyleClass().add("forms");
        forms.setHgap(18);
        forms.setVgap(10);
        String[] names = {"a", "b", "a · b"};
        long[] vals = {a, b, c};
        for (int i = 0; i < 3; i++) {
            Label n = new Label(names[i]);
            n.getStyleClass().addAll("math", "form-name");
            Label h = new Label(hex(vals[i]));
            h.getStyleClass().addAll("mono", "form-hex");
            Label d = new Label("= " + vals[i]);
            d.getStyleClass().addAll("mono", "muted");
            Label p = new Label(pretty(vals[i]));
            p.getStyleClass().add("math");
            forms.addRow(i, n, bitCells(vals[i], m, true), h, d, p);
            if (i == 2) forms.getChildren().forEach(nd -> {
                if (GridPane.getRowIndex(nd) == 2) nd.getStyleClass().add("strong");
            });
        }
        out.add(new VBox(14, eq, forms));

        // adim adim kaydir ve topla
        GridPane steps = new GridPane();
        steps.getStyleClass().add("steps");
        steps.setHgap(22);
        steps.setVgap(6);
        String[] heads = {"i", "b'nin " + "xⁱ katsayısı", "a · xⁱ mod f", "", "ara toplam"};
        for (int j = 0; j < heads.length; j++) {
            Label h = new Label(heads[j]);
            h.getStyleClass().add("steps-head");
            steps.add(h, j, 0);
        }
        long shifted = a, acc = 0;
        int row = 1;
        for (int i = 0; i < m; i++) {
            boolean bit = ((b >>> i) & 1) != 0;
            if (bit) acc ^= shifted;
            Label li = new Label(Integer.toString(i));
            li.getStyleClass().add("mono");
            Label lb = new Label(bit ? "1" : "0");
            lb.getStyleClass().addAll("bit", bit ? "bit-on" : "bit-off");
            Label ls = new Label(pretty(shifted));
            ls.getStyleClass().add("math");
            Label lu = new Label(bit ? "eklenir" : "atlanır");
            lu.getStyleClass().add(bit ? "tag-add" : "muted");
            Label la = new Label(pretty(acc));
            la.getStyleClass().add("math");
            if (!bit) {
                ls.getStyleClass().add("faded");
                la.getStyleClass().add("faded");
            }
            steps.addRow(row++, li, lb, ls, lu, la);
            shifted = GF2mApp.multiply(shifted, 2, f);
        }
        String rule = "x" + sup(m) + " = " + pretty(f ^ (1L << m));
        Label stepNote = new Label("Her satırda a bir kez daha x ile çarpılır; derece " + m
                + "'e ulaşırsa " + rule + " kuralıyla indirgenir. b'nin biti 1 olan satırlar XOR ile toplanır.");
        stepNote.getStyleClass().add("muted");
        stepNote.setWrapText(true);
        out.add(new VBox(10, sectionTitle("Kaydır ve topla adımları", null), stepNote, steps));
        return out;
    }

    // =====================================================================
    //  3) Matris carpimi
    // =====================================================================

    private final TextArea matA = new TextArea("2 3 1 1\n1 2 3 1\n1 1 2 3\n3 1 1 2");
    private final TextArea matB = new TextArea("0xD\n0x1\n0x5\n0x4");

    private void showMatrix() {
        addStyle(matA, "matrix-input");
        addStyle(matB, "matrix-input");
        matA.setPrefRowCount(6);
        matB.setPrefRowCount(6);
        // Altta uzun adim listesi olsa da giris kutulari kuculmesin.
        matA.setMinHeight(170);
        matB.setMinHeight(170);

        Button go = new Button("A × B hesapla");
        go.getStyleClass().add("primary");
        Label err = new Label();
        err.getStyleClass().add("error-text");
        err.setWrapText(true);

        VBox result = new VBox(12);

        Runnable compute = () -> {
            err.setText("");
            try {
                long[][] A = GF2mApp.parseMatrix(matA.getText(), f, "A");
                long[][] B = GF2mApp.parseMatrix(matB.getText(), f, "B");
                long[][] C = GF2mApp.matrixMultiply(A, B, f);
                FlowPane steps = new FlowPane(16, 16);
                for (int i = 0; i < C.length; i++) {
                    for (int j = 0; j < C[0].length; j++) {
                        steps.getChildren().add(cellSteps(A, B, i, j, C[i][j]));
                    }
                }
                result.getChildren().setAll(
                        sectionTitle("Adım adım",
                                "Her Cᵢⱼ, A'nın i. satırı ile B'nin j. sütununun çarpımıdır: karşılıklı elemanlar "
                                + "GF çarpımıyla çarpılır, sonra hepsi XOR ile toplanır. "
                                + "Bitler alt alta durduğu için XOR'u sütun sütun takip edebilirsin."),
                        steps,
                        sectionTitle("Sonuç: C = A × B", C.length + " × " + C[0].length
                                + " matris. Her hücrede üstte onaltılık, altta polinom."),
                        matrixGrid(C));
            } catch (IllegalArgumentException ex) {
                err.setText(ex.getMessage());
                result.getChildren().setAll(emptyState("Sonuç burada görünecek.",
                        "Hatalı girdiyi düzeltip tekrar hesapla."));
            }
        };
        go.setOnAction(e -> compute.run());

        HBox inputs = new HBox(20,
                labeled("A matrisi", matA),
                labeled("B matrisi", matB));
        HBox.setHgrow(inputs.getChildren().get(0), Priority.ALWAYS);
        HBox.setHgrow(inputs.getChildren().get(1), Priority.ALWAYS);
        inputs.setMinHeight(Region.USE_PREF_SIZE);

        ScrollPane sp = new ScrollPane(result);
        sp.setFitToWidth(true);
        sp.getStyleClass().add("plain-scroll");

        VBox page = new VBox(16,
                sectionTitle("İki matrisin çarpımı",
                        "Her satırı ayrı satıra yaz, elemanları boşluk ya da virgülle ayır. "
                        + "Polinomları boşluksuz yaz (x^2+1). Toplama XOR, çarpma f'ye göre GF çarpımıdır."),
                inputs, new HBox(12, go, err), sp);
        VBox.setVgrow(sp, Priority.ALWAYS);
        page.getStyleClass().add("page");
        content.setCenter(page);
        compute.run();
    }

    private static final String SUB = "₀₁₂₃₄₅₆₇₈₉";

    static String sub(int n) {
        StringBuilder sb = new StringBuilder();
        for (char c : Integer.toString(n).toCharArray()) sb.append(SUB.charAt(c - '0'));
        return sb.toString();
    }

    /** Cij alt indisi; indisler 9'u gecerse araya virgul koyar. */
    static String idx(int i, int j) {
        return i > 9 || j > 9 ? sub(i) + "," + sub(j) : sub(i) + sub(j);
    }

    /** Tek bir C[i][j] hucresinin satir x sutun hesabi. */
    private Node cellSteps(long[][] A, long[][] B, int i, int j, long cij) {
        int k = B.length;
        boolean showBits = m <= 16;

        Label title = new Label("C" + idx(i + 1, j + 1) + " = " + (i + 1) + ". satır · " + (j + 1) + ". sütun");
        title.getStyleClass().addAll("math", "strong");

        GridPane g = new GridPane();
        g.setHgap(12);
        g.setVgap(6);
        int row = 0;
        StringBuilder sumExpr = new StringBuilder();
        for (int t = 0; t < k; t++) {
            long a = A[i][t], b = B[t][j];
            long prod = GF2mApp.multiply(a, b, f);
            Label name = new Label("A" + idx(i + 1, t + 1) + "·B" + idx(t + 1, j + 1));
            name.getStyleClass().addAll("math", "muted");
            Label expr = new Label(hex(a) + " · " + hex(b));
            expr.getStyleClass().add("mono");
            Label eq = new Label("=");
            eq.getStyleClass().add("muted");
            Label ph = new Label(hex(prod));
            ph.getStyleClass().addAll("mono", "strong");
            Label pp = new Label(pretty(prod));
            pp.getStyleClass().addAll("math", "muted", "small-math");
            g.add(name, 0, row);
            g.add(expr, 1, row);
            g.add(eq, 2, row);
            g.add(ph, 3, row);
            if (showBits) g.add(bitCells(prod, m, false), 4, row);
            g.add(pp, 5, row);
            row++;
            if (t > 0) sumExpr.append(" ⊕ ");
            sumExpr.append(hex(prod));
        }

        Region rule = new Region();
        rule.getStyleClass().add("sum-rule");
        g.add(rule, 0, row++, 6, 1);

        Label sumName = new Label("⊕ toplam");
        sumName.getStyleClass().addAll("strong");
        Label sumE = new Label(sumExpr.toString());
        sumE.getStyleClass().add("mono");
        Label eq = new Label("=");
        eq.getStyleClass().add("muted");
        Label rh = new Label(hex(cij));
        rh.getStyleClass().addAll("mono", "strong", "sum-hex");
        Label rp = new Label(pretty(cij));
        rp.getStyleClass().addAll("math", "small-math");
        g.add(sumName, 0, row);
        g.add(sumE, 1, row);
        g.add(eq, 2, row);
        g.add(rh, 3, row);
        if (showBits) g.add(bitCells(cij, m, false), 4, row);
        g.add(rp, 5, row);

        VBox card = new VBox(10, title, g);
        card.getStyleClass().addAll("forms", "cell-card");
        return card;
    }

    private Node matrixGrid(long[][] C) {
        GridPane g = new GridPane();
        g.getStyleClass().add("matrix");
        g.setHgap(0);
        g.setVgap(0);
        for (int i = 0; i < C.length; i++) {
            for (int j = 0; j < C[0].length; j++) {
                Label h = new Label(hex(C[i][j]));
                h.getStyleClass().addAll("mono", "cell-hex");
                Label p = new Label(pretty(C[i][j]));
                p.getStyleClass().addAll("math", "cell-poly");
                VBox cell = new VBox(4, h, p);
                cell.getStyleClass().add("matrix-cell");
                g.add(cell, j, i);
            }
        }
        HBox bracket = new HBox(g);
        bracket.getStyleClass().add("matrix-bracket");
        bracket.setMaxWidth(Region.USE_PREF_SIZE);
        return bracket;
    }

    // =====================================================================
    //  4) Rabin indirgenemezlik testi, adim adim
    // =====================================================================

    private final TextField rabinIn = new TextField("x^4+x+1");

    private void openRabinFor(long p) {
        rabinIn.setText(asInput(p));
        ToggleButton tab = (ToggleButton) nav.getToggles().get(3);
        if (tab.isSelected()) showRabin();
        else tab.setSelected(true);
    }

    private void showRabin() {
        addStyle(rabinIn, "operand-input");
        rabinIn.setPrefColumnCount(20);
        Label inLabel = new Label("Test edilecek polinom f(x)");
        inLabel.getStyleClass().add("input-label");
        inLabel.setLabelFor(rabinIn);
        Label preview = new Label();
        preview.getStyleClass().addAll("preview", "math");
        livePreview(rabinIn, preview);

        Button go = new Button("Test et");
        go.getStyleClass().add("primary");
        Label err = new Label();
        err.getStyleClass().add("error-text");

        VBox result = new VBox(20);
        Runnable compute = () -> {
            err.setText("");
            try {
                long p = GF2mApp.parse(rabinIn.getText());
                int n = GF2mApp.deg(p);
                if (n < 1 || n > 62) throw new IllegalArgumentException("Derece 1 ile 62 arasında olmalı.");
                result.getChildren().setAll(rabinResult(p));
            } catch (IllegalArgumentException ex) {
                err.setText(ex.getMessage());
                result.getChildren().setAll(emptyState("Test sonucu burada görünecek.",
                        "Polinomu düzeltip tekrar \"Test et\"e bas."));
            }
        };
        go.setOnAction(e -> compute.run());
        rabinIn.setOnAction(e -> compute.run());

        HBox inputs = new HBox(12, new VBox(6, inLabel, rabinIn, preview), go);
        inputs.setAlignment(Pos.BOTTOM_LEFT);
        HBox.setMargin(go, new Insets(0, 0, 30, 0));

        VBox page = new VBox(16,
                sectionTitle("Rabin indirgenemezlik testi",
                        "n. dereceden f, GF(2) üzerinde ancak ve ancak şu iki koşul sağlanırsa indirgenemezdir: "
                        + "n'nin her p asal böleni için gcd(f, x^(2^(n/p)) − x) = 1, ve x^(2^n) ≡ x (mod f)."),
                inputs, err, result);
        page.getStyleClass().add("page");
        ScrollPane sp = new ScrollPane(page);
        sp.setFitToWidth(true);
        sp.getStyleClass().add("plain-scroll");
        content.setCenter(sp);
        compute.run();
    }

    private List<Node> rabinResult(long p) {
        int n = GF2mApp.deg(p);
        List<Node> out = new ArrayList<>();
        String fName = "f(x) = " + pretty(p);

        if (n == 1) {
            out.add(verdict(true, fName, null));
            out.add(stepCard("Neden?", List.of(note(
                    "Birinci dereceden bir polinom daha küçük dereceli iki polinomun çarpımı olamaz, "
                    + "bu yüzden her zaman indirgenemezdir. Test için başka adıma gerek yok."))));
            return out;
        }

        // kare alma zinciri: ch[j] = x^(2^j) mod f
        long[] ch = new long[n + 1];
        ch[0] = GF2mApp.mod(2, p);
        for (int j = 1; j <= n; j++) ch[j] = GF2mApp.multiply(ch[j - 1], ch[j - 1], p);
        long x = GF2mApp.mod(2, p);

        List<Integer> primes = GF2mApp.primeFactors(n);
        boolean allOk = true;

        // --- Adim 1 ---
        List<String> ps = primes.stream().map(String::valueOf).toList();
        Node step1 = stepCard("Adım 1: n'nin asal bölenleri", List.of(
                mathLine("n = deg f = " + n + ",   asal bölenleri: " + String.join(", ", ps)),
                note("Her p için k = n/p alınır. Adım 2, f'nin derecesi bu k'lardan birini bölen bir çarpanı "
                     + "olup olmadığına bakar. Derecesi n'i hiç bölmeyen çarpanları (örneğin 5. dereceden "
                     + "bir polinomun 2. dereceden çarpanını) ve tekrar eden çarpanları ise Adım 3 yakalar.")));

        // --- Adim 2 ---
        List<Node> s2 = new ArrayList<>();
        java.util.Set<Integer> keyRows = new java.util.TreeSet<>();
        keyRows.add(n);
        for (int pr : primes) {
            int k = n / pr;
            keyRows.add(k);
            long h = ch[k] ^ x;                         // x^(2^k) - x  (mod f)
            long g = GF2mApp.gcd(p, h);
            boolean ok = g == 1;
            allOk &= ok;
            VBox block = new VBox(6,
                    subHead("p = " + pr + ",   k = n/p = " + k),
                    mathLine(xPow2(k) + " ≡ " + pretty(ch[k]) + "   (mod f)"),
                    mathLine("h = " + xPow2(k) + " − x ≡ " + pretty(h)),
                    check(ok, "gcd(f, h) = " + pretty(g),
                            ok ? "Ortak çarpan yok: f'nin derecesi " + k + "'yı bölen bir çarpanı bulunmuyor."
                               : "Ortak çarpan var. x" + sup(1L << k) + " − x, derecesi " + k
                                 + "'yı bölen bütün indirgenemez polinomların çarpımıdır. gcd ≠ 1 olduğu için "
                                 + "f'nin bunlardan en az birini çarpan olarak içerdiği anlaşılır; derecesi "
                                 + k + " ≤ " + (n / 2) + " olduğundan f indirgenebilir."));
            block.getStyleClass().add("sub-block");
            s2.add(block);
        }
        Node step2 = stepCard("Adım 2: her p için gcd koşulu", s2);

        // --- Adim 3 ---
        boolean last = ch[n] == x;
        allOk &= last;
        Node step3 = stepCard("Adım 3: " + xPow2(n) + " ≡ x (mod f) mi?", List.of(
                mathLine(xPow2(n) + " ≡ " + pretty(ch[n]) + "   (mod f)"),
                check(last, last ? pretty(ch[n]) + " = x" : pretty(ch[n]) + " ≠ x",
                        last ? "f, x" + sup(1L << n) + " − x polinomunu bölüyor: bütün çarpanlarının derecesi "
                               + n + "'i bölüyor ve çarpanlar tekrar etmiyor."
                             : "f, x" + sup(1L << n) + " − x polinomunu bölmüyor: ya bir çarpanı tekrar ediyor "
                               + "ya da derecesi " + n + "'i bölmeyen bir çarpanı var.")));

        out.add(verdict(allOk, fName, allOk ? null : factorization(p)));

        VBox steps = new VBox(16, step1, step2, step3,
                stepCard("Sonuç", List.of(note(allOk
                        ? "Adım 2'deki hiçbir k için ortak çarpan çıkmadı, yani f'nin derecesi n'den küçük bir çarpanı yok. "
                          + "Adım 3 de f'nin tekrar eden çarpanı olmadığını gösteriyor. "
                          + "Bu yüzden f indirgenemez ve GF(2" + sup(n) + ") cismini kurmak için kullanılabilir."
                        : "Koşullardan en az biri sağlanmadı, bu yüzden f indirgenebilir. "
                          + "GF(2" + sup(n) + ") cismi bu polinomla kurulamaz; elemanlar bir cisim değil, "
                          + "sıfır bölenleri olan bir halka oluşturur."))));
        HBox.setHgrow(steps, Priority.ALWAYS);

        // --- kare alma zinciri ---
        GridPane chain = new GridPane();
        chain.getStyleClass().add("steps");
        chain.setHgap(18);
        chain.setVgap(6);
        String[] heads = {"j", "x^(2^j)", "mod f", "hex"};
        for (int c = 0; c < heads.length; c++) {
            Label h = new Label(heads[c]);
            h.getStyleClass().add("steps-head");
            chain.add(h, c, 0);
        }
        for (int j = 0; j <= n; j++) {
            Label lj = new Label(Integer.toString(j));
            lj.getStyleClass().add("mono");
            Label le = new Label(xPow2(j));
            le.getStyleClass().add("math");
            Label lv = new Label(pretty(ch[j]));
            lv.getStyleClass().add("math");
            Label lh = new Label(hex(ch[j]));
            lh.getStyleClass().addAll("mono", "muted");
            if (keyRows.contains(j)) {
                for (Label l : List.of(lj, le, lv, lh)) l.getStyleClass().add("chain-key");
            }
            chain.addRow(j + 1, lj, le, lv, lh);
        }
        VBox chainBox = new VBox(10,
                sectionTitle("Kare alma zinciri",
                        "Her satır bir öncekinin karesi, mod f. Üs çok büyük olsa da yalnızca n kez kare alınır. "
                        + "Testte kullanılan satırlar kalın."),
                chain);
        chainBox.setMinWidth(340);
        chainBox.setPrefWidth(420);

        HBox body = new HBox(28, steps, chainBox);
        out.add(body);
        return out;
    }

    /** Deneme bolmesiyle carpanlara ayirma (derece <= 40). */
    private static String factorization(long p) {
        if (GF2mApp.deg(p) > 40) return null;
        java.util.LinkedHashMap<Long, Integer> fs = new java.util.LinkedHashMap<>();
        long rest = p;
        for (long g = 2; 2 * GF2mApp.deg(g) <= GF2mApp.deg(rest); g++) {
            while (GF2mApp.mod(rest, g) == 0) {
                fs.merge(g, 1, Integer::sum);
                rest = div(rest, g);
            }
        }
        if (GF2mApp.deg(rest) > 0) fs.merge(rest, 1, Integer::sum);
        StringBuilder sb = new StringBuilder();
        for (var e : fs.entrySet()) {
            if (sb.length() > 0) sb.append(" · ");
            String t = pretty(e.getKey());
            boolean wrap = t.contains("+") && (fs.size() > 1 || e.getValue() > 1);
            sb.append(wrap ? "(" + t + ")" : t);
            if (e.getValue() > 1) sb.append(sup(e.getValue()));
        }
        return sb.toString();
    }

    private static long div(long a, long b) {
        long q = 0;
        int db = GF2mApp.deg(b);
        while (GF2mApp.deg(a) >= db) {
            int s = GF2mApp.deg(a) - db;
            q ^= 1L << s;
            a ^= b << s;
        }
        return q;
    }

    private static Node verdict(boolean ok, String fName, String factors) {
        Label head = new Label(fName);
        head.getStyleClass().addAll("math", "equation");
        Label tag = new Label(ok ? "indirgenemez" : "indirgenebilir");
        tag.getStyleClass().addAll("chip", ok ? "chip-ok" : "chip-bad");
        HBox top = new HBox(14, head, tag);
        top.setAlignment(Pos.CENTER_LEFT);
        VBox v = new VBox(8, top);
        if (factors != null) {
            Label fl = new Label("Çarpanları: " + factors);
            fl.getStyleClass().addAll("math", "factor-line");
            v.getChildren().add(fl);
        }
        v.getStyleClass().addAll("verdict", ok ? "verdict-ok" : "verdict-bad");
        return v;
    }

    private static Node stepCard(String title, List<Node> body) {
        Label t = new Label(title);
        t.getStyleClass().add("step-title");
        VBox v = new VBox(10, t);
        v.getChildren().addAll(body);
        v.getStyleClass().add("forms");
        return v;
    }

    private static Label subHead(String s) {
        Label l = new Label(s);
        l.getStyleClass().addAll("math", "strong");
        return l;
    }

    private static Label mathLine(String s) {
        Label l = new Label(s);
        l.getStyleClass().add("math");
        l.setWrapText(true);
        return l;
    }

    private static Label note(String s) {
        Label l = new Label(s);
        l.getStyleClass().add("muted");
        l.setWrapText(true);
        return l;
    }

    private static Node check(boolean ok, String claim, String why) {
        Label mark = new Label(ok ? "✓" : "✗");
        mark.getStyleClass().addAll("mark", ok ? "mark-ok" : "mark-bad");
        Label c = new Label(claim);
        c.getStyleClass().addAll("math", "strong");
        HBox row = new HBox(10, mark, c);
        row.setAlignment(Pos.CENTER_LEFT);
        return new VBox(4, row, note(why));
    }

    // =====================================================================
    //  Ortak parcalar
    // =====================================================================

    private static VBox sectionTitle(String title, String sub) {
        Label t = new Label(title);
        t.getStyleClass().add("section-title");
        VBox box = new VBox(4, t);
        if (sub != null) {
            Label s = new Label(sub);
            s.getStyleClass().add("muted");
            s.setWrapText(true);
            box.getChildren().add(s);
        }
        return box;
    }

    private static VBox labeled(String text, Node n) {
        Label l = new Label(text);
        l.getStyleClass().add("input-label");
        if (n instanceof Control c) l.setLabelFor(c);
        return new VBox(6, l, n);
    }

    private static Node emptyState(String title, String hint) {
        Label t = new Label(title);
        t.getStyleClass().add("empty-title");
        Label h = new Label(hint);
        h.getStyleClass().add("muted");
        VBox v = new VBox(6, t, h);
        v.getStyleClass().add("empty");
        v.setPadding(new Insets(40));
        return v;
    }
}
