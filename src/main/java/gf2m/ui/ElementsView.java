package gf2m.ui;

import gf2m.GF2m;
import javafx.animation.PauseTransition;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleIntegerProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.beans.property.StringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.collections.transformation.FilteredList;
import javafx.collections.transformation.SortedList;
import javafx.concurrent.Task;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressBar;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.util.Duration;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.BiConsumer;

/**
 * Requirement 1 view: Enumerates GF(2^m) elements with sortable SortedList table,
 * zero-allocation debounced live filtering, race-safe background loading for m = 13..20,
 * bounded CSV clipboard export, and a clean bit/power/inverse inspector.
 */
final class ElementsView extends BorderPane {

    static final int MAX_CSV_CLIPBOARD_ROWS = 16_384;

    static final class ElementRow {
        final int value;
        final String indexStr;
        final String binStr;
        final String hexStr;
        final String polyStr;
        final String powStr;
        final int logExp;
        final String searchKey;

        ElementRow(int value, String binStr, String hexStr, String polyStr, String powStr, int logExp) {
            this.value = value;
            this.indexStr = Integer.toString(value);
            this.binStr = binStr;
            this.hexStr = hexStr;
            this.polyStr = polyStr;
            this.powStr = powStr;
            this.logExp = logExp;
            this.searchKey = (this.indexStr + "\n" + binStr + "\n" + hexStr + "\n" + polyStr + "\n" + powStr)
                .toLowerCase(Locale.ROOT);
        }
    }

    private final ObjectProperty<GF2m> activeField;
    private final StringProperty varSymbol;
    private final BiConsumer<Integer, Boolean> sendToMultiply;

    final TextField filterField = new TextField();
    final Label countLabel = new Label();
    final Button copyCsvBtn = new Button("CSV Kopyala");
    final ProgressBar progressBar = new ProgressBar();

    final TableView<ElementRow> table = new TableView<>();
    final ObservableList<ElementRow> masterRows = FXCollections.observableArrayList();
    final FilteredList<ElementRow> filteredRows = new FilteredList<>(masterRows, r -> true);
    final SortedList<ElementRow> sortedRows = new SortedList<>(filteredRows);
    final VBox emptyOverlay = new VBox(8);
    final Label emptyTitle = new Label();
    final Label emptyDetail = new Label();

    // Streamlined right inspector (256px)
    final Label inspHeader = new Label("—");
    final Label inspPoly = new Label("—");
    final Label inspHexDec = new Label("—");
    final FlowPane bitStripPane = new FlowPane(4, 4);
    final Label inspPower = new Label("—");
    final Label inspInverse = new Label("—");
    final Button jumpInvBtn = new Button("Git →");
    final Button sendABtn = new Button("a'ya Gönder");
    final Button sendBBtn = new Button("b'ye Gönder");

    private int currentInverseVal = -1;
    private long loadGeneration = 0L;
    private Task<List<ElementRow>> runningTask;
    private boolean bypassFilterDebounce = false;

    private final PauseTransition filterDebounce = new PauseTransition(Duration.millis(150));
    private final PauseTransition copyFeedbackReset = new PauseTransition(Duration.seconds(1.6));
    private final ExecutorService loaderExecutor = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "gf2m-elements-loader");
        t.setDaemon(true);
        return t;
    });

    ElementsView(
        ObjectProperty<GF2m> activeField,
        StringProperty varSymbol,
        BiConsumer<Integer, Boolean> sendToMultiply
    ) {
        this.activeField = activeField;
        this.varSymbol = varSymbol;
        this.sendToMultiply = sendToMultiply;

        sortedRows.comparatorProperty().bind(table.comparatorProperty());

        filterDebounce.setOnFinished(e -> applyFilterNow(filterField.getText()));
        copyFeedbackReset.setOnFinished(e -> copyCsvBtn.setText("CSV Kopyala"));

        setTop(buildToolbar());
        setCenter(buildTableArea());
        setRight(buildInspector());

        activeField.addListener((obs, oldV, newV) -> rebuildRows());
        varSymbol.addListener((obs, oldV, newV) -> rebuildRows());
        filterField.textProperty().addListener((obs, oldV, newV) -> {
            if (bypassFilterDebounce || masterRows.size() <= 4096) {
                filterDebounce.stop();
                applyFilterNow(newV);
            } else {
                filterDebounce.playFromStart();
            }
        });

        rebuildRows();
    }

    private HBox buildToolbar() {
        Label heading = new Label("GF(2^m) Elemanları");
        heading.getStyleClass().add("view-heading");

        filterField.setPromptText("Ara: 0x7, 111, x+1...");
        filterField.setPrefWidth(240);
        filterField.getStyleClass().add("mono");

        countLabel.getStyleClass().add("muted-text");

        progressBar.setPrefWidth(110);
        progressBar.setVisible(false);
        progressBar.setManaged(false);

        copyCsvBtn.getStyleClass().add("btn-secondary");
        copyCsvBtn.setOnAction(e -> copyCsv());

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        HBox bar = new HBox(12, heading, filterField, countLabel, progressBar, spacer, copyCsvBtn);
        bar.setAlignment(Pos.CENTER_LEFT);
        bar.getStyleClass().add("section-bar");
        return bar;
    }

    private StackPane buildTableArea() {
        TableColumn<ElementRow, Number> colIdx = new TableColumn<>("#");
        colIdx.setCellValueFactory(c -> new SimpleIntegerProperty(c.getValue().value));
        colIdx.setPrefWidth(72);
        colIdx.setMinWidth(56);
        colIdx.setMaxWidth(96);

        TableColumn<ElementRow, String> colBin = new TableColumn<>("Binary");
        colBin.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().binStr));
        colBin.setPrefWidth(140);
        colBin.setMinWidth(90);

        TableColumn<ElementRow, String> colHex = new TableColumn<>("Hex");
        colHex.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().hexStr));
        colHex.setPrefWidth(92);
        colHex.setMinWidth(72);
        colHex.setMaxWidth(120);

        TableColumn<ElementRow, String> colPoly = new TableColumn<>("Polinom");
        colPoly.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().polyStr));
        colPoly.setPrefWidth(280);
        colPoly.setMinWidth(160);

        TableColumn<ElementRow, Number> colPow = new TableColumn<>("Kuvvet (g^k)");
        colPow.setCellValueFactory(c -> new SimpleIntegerProperty(c.getValue().logExp));
        colPow.setCellFactory(col -> new javafx.scene.control.TableCell<>() {
            @Override
            protected void updateItem(Number item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setText(null);
                } else {
                    int exp = item.intValue();
                    setText(exp < 0 ? "—" : ("g^" + exp));
                }
            }
        });
        colPow.setPrefWidth(120);
        colPow.setMinWidth(96);
        colPow.setMaxWidth(160);

        table.getColumns().setAll(List.of(colIdx, colBin, colHex, colPoly, colPow));
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        table.setItems(sortedRows);
        table.setPlaceholder(new Label("Filtre ile eşleşen eleman yok."));

        table.getSelectionModel().selectedItemProperty().addListener((obs, oldRow, newRow) -> updateInspector(newRow));

        emptyTitle.getStyleClass().add("view-heading");
        emptyDetail.getStyleClass().add("muted-text");
        emptyDetail.setWrapText(true);
        emptyDetail.setMaxWidth(420);
        emptyDetail.setAlignment(Pos.CENTER);

        emptyOverlay.setAlignment(Pos.CENTER);
        emptyOverlay.setPadding(new Insets(32));
        emptyOverlay.getChildren().addAll(emptyTitle, emptyDetail);
        emptyOverlay.setVisible(false);

        StackPane host = new StackPane(table, emptyOverlay);
        host.setPadding(new Insets(16, 20, 16, 20));
        return host;
    }

    private VBox buildInspector() {
        Label title = new Label("Eleman İnceleyici");
        title.getStyleClass().add("section-title");

        inspHeader.getStyleClass().add("hero-value");
        inspPoly.getStyleClass().add("kv-val");
        inspPoly.setWrapText(true);
        inspHexDec.getStyleClass().add("muted-text");
        inspHexDec.setWrapText(true);

        VBox heroBlock = new VBox(2, inspHeader, inspPoly, inspHexDec);

        Label bitTitle = new Label("Bitler");
        bitTitle.getStyleClass().add("kv-key");

        Label powTitle = new Label("Üreteç Kuvveti");
        powTitle.getStyleClass().add("kv-key");
        inspPower.getStyleClass().add("kv-val");

        Label invTitle = new Label("Çarpımsal Ters (a⁻¹)");
        invTitle.getStyleClass().add("kv-key");
        inspInverse.getStyleClass().add("kv-val");
        inspInverse.setWrapText(true);

        jumpInvBtn.getStyleClass().add("inline-link-btn");
        jumpInvBtn.setMinWidth(Region.USE_PREF_SIZE);
        jumpInvBtn.setDisable(true);
        jumpInvBtn.setOnAction(e -> {
            if (currentInverseVal >= 0) {
                selectElement(currentInverseVal);
            }
        });
        HBox invRow = new HBox(8, inspInverse, new Region(), jumpInvBtn);
        invRow.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(invRow.getChildren().get(1), Priority.ALWAYS);

        sendABtn.getStyleClass().add("btn-secondary");
        sendABtn.setMaxWidth(Double.MAX_VALUE);
        sendABtn.setDisable(true);
        sendABtn.setOnAction(e -> sendSelectedToMultiply(true));

        sendBBtn.getStyleClass().add("btn-secondary");
        sendBBtn.setMaxWidth(Double.MAX_VALUE);
        sendBBtn.setDisable(true);
        sendBBtn.setOnAction(e -> sendSelectedToMultiply(false));

        HBox.setHgrow(sendABtn, Priority.ALWAYS);
        HBox.setHgrow(sendBBtn, Priority.ALWAYS);
        HBox sendBox = new HBox(8, sendABtn, sendBBtn);

        Region spacer = new Region();
        VBox.setVgrow(spacer, Priority.ALWAYS);

        VBox pane = new VBox(12,
            title,
            heroBlock,
            new VBox(6, bitTitle, bitStripPane),
            new VBox(2, powTitle, inspPower),
            new VBox(4, invTitle, invRow),
            spacer,
            sendBox
        );
        pane.setPrefWidth(260);
        pane.setMinWidth(248);
        pane.getStyleClass().add("inspector-pane");
        return pane;
    }

    private void sendSelectedToMultiply(boolean asA) {
        ElementRow row = table.getSelectionModel().getSelectedItem();
        GF2m gf = activeField.get();
        if (row != null && row.value >= 0 && row.value < gf.getOrder()) {
            sendToMultiply.accept(row.value, asA);
        }
    }

    void selectElement(int value) {
        for (int i = 0; i < sortedRows.size(); i++) {
            if (sortedRows.get(i).value == value) {
                table.getSelectionModel().select(i);
                table.scrollTo(Math.max(0, i - 3));
                return;
            }
        }
        if (!filterField.getText().isEmpty()) {
            filterDebounce.stop();
            bypassFilterDebounce = true;
            filterField.clear();
            bypassFilterDebounce = false;
            for (int i = 0; i < sortedRows.size(); i++) {
                if (sortedRows.get(i).value == value) {
                    table.getSelectionModel().select(i);
                    table.scrollTo(Math.max(0, i - 3));
                    return;
                }
            }
        }
    }

    private void rebuildRows() {
        loadGeneration++;
        final long gen = loadGeneration;

        if (runningTask != null) {
            runningTask.cancel(true);
            runningTask = null;
        }
        filterDebounce.stop();
        progressBar.setVisible(false);
        progressBar.setManaged(false);

        GF2m gf = activeField.get();
        String var = varSymbol.get();

        if (gf.getDegree() > GF2m.MAX_ENUMERABLE_DEGREE) {
            masterRows.clear();
            table.setVisible(false);
            emptyOverlay.setVisible(true);
            emptyTitle.setText("2^" + gf.getDegree() + " Eleman Listelenemiyor");
            emptyDetail.setText("Bellek koruması nedeniyle tüm eleman tablosu m <= "
                + GF2m.MAX_ENUMERABLE_DEGREE + " (en fazla 1.048.576 eleman) için üretilir. "
                + "Bu cisimde Eleman Çarpımı ve Matris Çarpımı modülleri tam performansla çalışır.");
            countLabel.setText("Sınır: m <= " + GF2m.MAX_ENUMERABLE_DEGREE);
            copyCsvBtn.setDisable(true);
            updateInspector(null);
            return;
        }

        table.setVisible(true);
        emptyOverlay.setVisible(false);

        if (gf.getDegree() <= 12) {
            List<ElementRow> rows = computeRows(gf, var, null);
            masterRows.setAll(rows);
            copyCsvBtn.setDisable(false);
            updateCountLabel();
            if (!sortedRows.isEmpty()) {
                int target = sortedRows.size() > 1 ? 1 : 0;
                table.getSelectionModel().select(target);
            } else {
                updateInspector(null);
            }
            return;
        }

        // Clear stale rows immediately so old field values can never be clicked/inspected
        masterRows.clear();
        updateInspector(null);
        copyCsvBtn.setDisable(true);
        progressBar.setProgress(-1);
        progressBar.setVisible(true);
        progressBar.setManaged(true);
        countLabel.setText("2^" + gf.getDegree() + " eleman üretiliyor...");

        Task<List<ElementRow>> task = new Task<>() {
            @Override
            protected List<ElementRow> call() {
                return computeRows(gf, var, this::isCancelled);
            }
        };
        runningTask = task;

        task.setOnSucceeded(ev -> {
            if (gen != loadGeneration) {
                return;
            }
            progressBar.setVisible(false);
            progressBar.setManaged(false);
            List<ElementRow> rows = task.getValue();
            masterRows.setAll(rows);
            copyCsvBtn.setDisable(rows.isEmpty());
            updateCountLabel();
            if (!sortedRows.isEmpty()) {
                table.getSelectionModel().select(Math.min(1, sortedRows.size() - 1));
            }
        });
        task.setOnFailed(ev -> {
            if (gen == loadGeneration) {
                progressBar.setVisible(false);
                progressBar.setManaged(false);
                countLabel.setText("Yükleme hatası");
            }
        });
        task.setOnCancelled(ev -> {
            if (gen == loadGeneration) {
                progressBar.setVisible(false);
                progressBar.setManaged(false);
            }
        });
        loaderExecutor.submit(task);
    }

    private static List<ElementRow> computeRows(GF2m gf, String var, java.util.function.BooleanSupplier cancelled) {
        if (cancelled != null && cancelled.getAsBoolean()) {
            return List.of();
        }
        int[] elements = gf.generateElements();
        int gen = gf.findPrimitiveElement();
        if (cancelled != null && cancelled.getAsBoolean()) {
            return List.of();
        }
        int[] log = gf.buildLogTable(gen);
        List<ElementRow> rows = new ArrayList<>(elements.length);
        for (int e : elements) {
            if (cancelled != null && cancelled.getAsBoolean()) {
                return List.of();
            }
            String powStr = (e == 0) ? "—" : ("g^" + log[e]);
            rows.add(new ElementRow(
                e,
                gf.formatBinary(e),
                gf.formatHex(e),
                gf.formatPoly(e, var),
                powStr,
                log[e]
            ));
        }
        return rows;
    }

    private void applyFilterNow(String query) {
        String q = (query == null) ? "" : query.trim().toLowerCase(Locale.ROOT);
        filteredRows.setPredicate(row -> q.isEmpty() || row.searchKey.contains(q));
        updateCountLabel();
    }

    private void updateCountLabel() {
        int total = masterRows.size();
        int shown = filteredRows.size();
        if (shown == total) {
            countLabel.setText(total + " eleman");
        } else {
            countLabel.setText(shown + " / " + total + " eleman");
        }
    }

    private void updateInspector(ElementRow row) {
        GF2m gf = activeField.get();
        String var = varSymbol.get();
        bitStripPane.getChildren().clear();

        if (row == null || row.value < 0 || row.value >= gf.getOrder()) {
            inspHeader.setText("—");
            inspPoly.setText("Seçili eleman yok");
            inspHexDec.setText("—");
            inspPower.setText("—");
            inspInverse.setText("—");
            currentInverseVal = -1;
            jumpInvBtn.setDisable(true);
            sendABtn.setDisable(true);
            sendBBtn.setDisable(true);
            return;
        }

        inspHeader.setText(row.hexStr);
        inspPoly.setText(row.polyStr);
        inspHexDec.setText("Ondalık " + row.value + " · İkili " + row.binStr);

        int m = gf.getDegree();
        int maxBits = Math.min(m, 30);
        for (int bit = maxBits - 1; bit >= 0; bit--) {
            boolean on = ((row.value >>> bit) & 1) != 0;
            Label digit = new Label(on ? "1" : "0");
            digit.getStyleClass().add(on ? "bit-digit-on" : "bit-digit-off");
            Label pow = new Label(bit == 0 ? "1" : (bit == 1 ? var : var + "^" + bit));
            pow.getStyleClass().add("bit-pow");
            VBox cell = new VBox(1, digit, pow);
            cell.getStyleClass().add(on ? "bit-cell-on" : "bit-cell-off");
            bitStripPane.getChildren().add(cell);
        }

        if (row.value == 0) {
            inspPower.setText("0 (toplamsal birim)");
            inspInverse.setText("Tersi yoktur");
            currentInverseVal = -1;
            jumpInvBtn.setDisable(true);
        } else {
            inspPower.setText(row.powStr);
            int inv = gf.inverse(row.value);
            currentInverseVal = inv;
            inspInverse.setText(gf.formatHex(inv) + " (" + gf.formatPoly(inv, var) + ")");
            jumpInvBtn.setDisable(false);
        }
        sendABtn.setDisable(false);
        sendBBtn.setDisable(false);
    }

    private void copyCsv() {
        if (sortedRows.size() > MAX_CSV_CLIPBOARD_ROWS) {
            copyCsvBtn.setText("En fazla 16.384 satır");
            copyFeedbackReset.playFromStart();
            return;
        }
        StringBuilder sb = new StringBuilder("Index,Binary,Hex,Polynomial,Power\n");
        for (ElementRow r : sortedRows) {
            sb.append(r.indexStr).append(',')
                .append(r.binStr).append(',')
                .append(r.hexStr).append(",\"")
                .append(r.polyStr).append("\",")
                .append(r.powStr).append('\n');
        }
        ClipboardContent content = new ClipboardContent();
        content.putString(sb.toString());
        Clipboard.getSystemClipboard().setContent(content);

        copyCsvBtn.setText("Kopyalandı ✓");
        copyFeedbackReset.playFromStart();
    }
}
