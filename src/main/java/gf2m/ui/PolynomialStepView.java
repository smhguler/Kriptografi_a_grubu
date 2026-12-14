package gf2m.ui;

import gf2m.GF2m;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.property.StringProperty;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Step 1 view: Calm, focused irreducible polynomial selector.
 * Every subsequent step (Elements, Multiplication, Matrix Multiplication) runs over this P(x).
 */
final class PolynomialStepView extends StackPane {

    record Preset(String label, String polyExpr) {
    }

    static final List<Preset> PRESETS = List.of(
        new Preset("GF(2³) · x³ + x + 1", "x^3 + x + 1"),
        new Preset("GF(2⁴) · x⁴ + x + 1", "x^4 + x + 1"),
        new Preset("AES GF(2⁸) · 0x11B", "x^8 + x^4 + x^3 + x + 1"),
        new Preset("GF(2¹⁶) · x¹⁶ + x⁵ + x³ + x² + 1", "x^16 + x^5 + x^3 + x^2 + 1")
    );

    private final ObjectProperty<GF2m> activeField;
    private final StringProperty varSymbol;
    private final Runnable onProceed;

    final BooleanProperty polyValid = new SimpleBooleanProperty(true);
    final TextField polyInput = new TextField("x^3 + x + 1");
    final Label statusPill = new Label();
    final Label statusDetail = new Label();
    final List<Button> presetButtons = new ArrayList<>();

    final Label metaDegree = new Label();
    final Label metaOrder = new Label();
    final Label metaHexBin = new Label();
    final Label metaGenerator = new Label();

    private boolean suppressInputSync = false;

    PolynomialStepView(
        ObjectProperty<GF2m> activeField,
        StringProperty varSymbol,
        Runnable onProceed
    ) {
        this.activeField = activeField;
        this.varSymbol = varSymbol;
        this.onProceed = onProceed;

        setPadding(new Insets(32, 24, 32, 24));
        setAlignment(Pos.CENTER);

        VBox card = buildCard();
        card.setMaxWidth(640);
        card.setPrefWidth(640);
        card.setMaxHeight(Region.USE_PREF_SIZE);
        getChildren().add(card);

        polyInput.textProperty().addListener((obs, oldV, newV) -> onPolyEdited(newV));
        polyInput.setOnAction(e -> {
            if (polyValid.get()) {
                onProceed.run();
            }
        });

        activeField.addListener((obs, oldV, newV) -> refreshDisplay(newV, false));
        varSymbol.addListener((obs, oldV, newV) -> refreshDisplay(activeField.get(), true));

        refreshDisplay(activeField.get(), false);
    }

    private VBox buildCard() {
        Label title = new Label("1. İndirgenemez Polinomu Belirleyin");
        title.getStyleClass().add("wizard-title");

        Label subtitle = new Label(
            "Eleman üretimi, eleman çarpımı ve matris çarpımı aşamalarının tamamı burada seçtiğiniz P(x) sonlu cismi üzerinde ilerler."
        );
        subtitle.getStyleClass().add("muted-text");
        subtitle.setWrapText(true);

        Label inputLbl = new Label("İndirgenemez Polinom P(x)");
        inputLbl.getStyleClass().add("field-label");

        polyInput.getStyleClass().add("poly-hero-input");
        polyInput.setPromptText("Örn: x^3 + x + 1, x^8 + x^4 + x^3 + x + 1, 0x11B veya 0b1011");

        Label formatHint = new Label("Desteklenen biçimler: polinom (x^3 + x + 1, α^3 + α + 1), hex (0x11B), ikili (0b1011), ondalık");
        formatHint.getStyleClass().add("muted-text");
        formatHint.setWrapText(true);

        // Quick preset chips
        Label presetsLbl = new Label("Hazır Cisimler");
        presetsLbl.getStyleClass().add("kv-key");
        FlowPane presetsPane = new FlowPane(8, 8);
        for (Preset p : PRESETS) {
            Button btn = new Button(p.label());
            btn.getStyleClass().add("preset-chip");
            btn.setOnAction(e -> setFieldExplicit(GF2m.fromString(p.polyExpr())));
            presetButtons.add(btn);
            presetsPane.getChildren().add(btn);
        }

        // Validation status row
        statusPill.getStyleClass().add("status-ok");
        statusDetail.getStyleClass().add("muted-text");
        statusDetail.setWrapText(true);
        HBox statusRow = new HBox(10, statusPill, statusDetail);
        statusRow.setAlignment(Pos.CENTER_LEFT);

        // Live metadata strip
        for (Label l : List.of(metaDegree, metaOrder, metaHexBin, metaGenerator)) {
            l.getStyleClass().add("kv-val");
        }
        HBox metaRow = new HBox(28,
            metaPair("Derece (m)", metaDegree),
            metaPair("Eleman (2^m)", metaOrder),
            metaPair("Hex · İkili", metaHexBin),
            metaPair("Üreteç (g)", metaGenerator)
        );
        metaRow.setAlignment(Pos.CENTER_LEFT);
        metaRow.setPadding(new Insets(12, 14, 12, 14));
        metaRow.getStyleClass().add("summary-panel");

        VBox card = new VBox(16,
            new VBox(4, title, subtitle),
            new VBox(6, inputLbl, polyInput, formatHint),
            new VBox(6, presetsLbl, presetsPane),
            statusRow,
            metaRow
        );
        card.getStyleClass().add("wizard-card");
        return card;
    }

    private static VBox metaPair(String key, Label val) {
        Label k = new Label(key);
        k.getStyleClass().add("kv-key");
        VBox box = new VBox(2, k, val);
        HBox.setHgrow(box, Priority.SOMETIMES);
        return box;
    }

    void setFieldExplicit(GF2m gf) {
        suppressInputSync = true;
        polyInput.setText(GF2m.formatPolyStatic(gf.getPoly(), varSymbol.get()));
        suppressInputSync = false;
        if (gf.equals(activeField.get())) {
            refreshDisplay(gf, false);
        } else {
            activeField.set(gf);
        }
    }

    void focusInput() {
        polyInput.requestFocus();
        polyInput.selectAll();
    }

    private void onPolyEdited(String raw) {
        if (suppressInputSync) {
            return;
        }
        try {
            GF2m parsed = GF2m.fromString(raw);
            if (parsed.equals(activeField.get())) {
                refreshDisplay(parsed, false);
            } else {
                activeField.set(parsed);
            }
        } catch (IllegalArgumentException e) {
            polyValid.set(false);
            if (!polyInput.getStyleClass().contains("input-error")) {
                polyInput.getStyleClass().add("input-error");
            }
            statusPill.getStyleClass().setAll("status-err");
            statusPill.setText("Geçersiz / İndirgenebilir");
            statusDetail.setText("Devam etmek için GF(2) üzerinde indirgenemez bir polinom girin.");
            clearPresetHighlights();
        }
    }

    private void refreshDisplay(GF2m gf, boolean fromVarToggle) {
        String var = varSymbol.get();
        int gen = gf.findPrimitiveElement();

        if (!fromVarToggle) {
            polyValid.set(true);
            polyInput.getStyleClass().remove("input-error");
            statusPill.getStyleClass().setAll("status-ok");
            statusPill.setText("İndirgenemez · GF(2^" + gf.getDegree() + ")");
            statusDetail.setText(gf.isPrimitive()
                ? "İlkel polinom (x doğrudan üreteçtir) — tüm aşamalar hazır."
                : "Geçerli sonlu cisim — en küçük üreteç otomatik seçildi (g = " + gf.formatPoly(gen, var) + ").");
        }

        // Sync text cleanly without wiping half-typed invalid edits on var toggle
        suppressInputSync = true;
        String currentText = polyInput.getText();
        try {
            if (GF2m.parse(currentText) == gf.getPoly()) {
                if (fromVarToggle && (currentText.contains("x") || currentText.contains("X")
                    || currentText.contains("\u03B1") || currentText.contains("\u0391"))) {
                    polyInput.setText(GF2m.formatPolyStatic(gf.getPoly(), var));
                }
            } else if (!fromVarToggle) {
                polyInput.setText(GF2m.formatPolyStatic(gf.getPoly(), var));
            }
        } catch (IllegalArgumentException ignored) {
            if (!fromVarToggle) {
                polyInput.setText(GF2m.formatPolyStatic(gf.getPoly(), var));
            }
        }
        suppressInputSync = false;

        metaDegree.setText("m = " + gf.getDegree());
        metaOrder.setText(String.format(Locale.ROOT, "%,d", gf.getOrder()));
        metaHexBin.setText("0x" + Integer.toHexString(gf.getPoly()).toUpperCase(Locale.ROOT)
            + " · " + Integer.toBinaryString(gf.getPoly()));
        metaGenerator.setText(gf.formatPoly(gen, var) + (gf.isPrimitive() ? " · İlkel" : ""));

        for (int i = 0; i < PRESETS.size(); i++) {
            Button btn = presetButtons.get(i);
            btn.getStyleClass().remove("preset-chip-active");
            if (polyValid.get() && GF2m.parse(PRESETS.get(i).polyExpr()) == gf.getPoly()) {
                btn.getStyleClass().add("preset-chip-active");
            }
        }
    }

    private void clearPresetHighlights() {
        for (Button btn : presetButtons) {
            btn.getStyleClass().remove("preset-chip-active");
        }
    }
}
