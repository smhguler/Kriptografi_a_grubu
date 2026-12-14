package gf2m.ui;

import gf2m.GF2m;
import javafx.animation.FadeTransition;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.beans.property.StringProperty;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.control.Tooltip;
import javafx.scene.image.PixelReader;
import javafx.scene.image.WritableImage;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyCodeCombination;
import javafx.scene.input.KeyCombination;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.shape.SVGPath;
import javafx.stage.Stage;
import javafx.util.Duration;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * 4-step staged desktop GUI for GF(2^m):
 * Step 1: Choose irreducible polynomial P(x)
 * Step 2: Generate & inspect GF(2^m) elements under P(x)
 * Step 3: Multiply elements under P(x)
 * Step 4: Multiply matrices under P(x)
 */
public final class GF2mApp extends Application {

    enum Step {
        POLYNOMIAL(1, "Polinom"),
        ELEMENTS(2, "Elemanlar"),
        MULTIPLY(3, "Eleman Çarpımı"),
        MATRIX(4, "Matris Çarpımı");

        final int number;
        final String label;

        Step(int number, String label) {
            this.number = number;
            this.label = label;
        }
    }

    final ObjectProperty<GF2m> activeField = new SimpleObjectProperty<>(GF2m.fromString("x^3 + x + 1"));
    final StringProperty varSymbol = new SimpleStringProperty("x");
    final BooleanProperty darkTheme = new SimpleBooleanProperty(true);

    Scene scene;
    final List<Button> stepButtons = new ArrayList<>();
    private final List<Label> stepNumBadges = new ArrayList<>();

    HBox contextStrip;
    Label contextFieldLabel;
    Button changePolyBtn;

    ToggleButton varXBtn;
    ToggleButton varAlphaBtn;
    Button themeBtn;
    private SVGPath themeIcon;

    Button backBtn;
    Label stepCounterLabel;
    Button nextBtn;

    StackPane workspaceHost;
    PolynomialStepView polynomialView;
    ElementsView elementsView;
    MultiplyView multiplyView;
    MatrixView matrixView;
    Step currentStep = Step.POLYNOMIAL;
    private int highestStepReached = 1;

    private String darkCssUrl;
    private String lightCssUrl;
    private String baseCssUrl;

    public static void main(String[] args) {
        launch(args);
    }

    @Override
    public void start(Stage stage) {
        darkCssUrl = resourceUrl("theme-dark.css");
        lightCssUrl = resourceUrl("theme-light.css");
        baseCssUrl = resourceUrl("theme-base.css");

        polynomialView = new PolynomialStepView(activeField, varSymbol, () -> confirmAndGo(Step.ELEMENTS, true));
        elementsView = new ElementsView(activeField, varSymbol, (val, asA) -> {
            multiplyView.setInputValue(val, asA);
            goToStep(Step.MULTIPLY, true);
        });
        multiplyView = new MultiplyView(activeField, varSymbol, this::applyActiveField);
        matrixView = new MatrixView(activeField, varSymbol, this::applyActiveField);

        BorderPane shell = new BorderPane();
        shell.getStyleClass().add("app-shell");
        shell.setTop(new VBox(buildStepperHeader(), buildContextStrip()));

        workspaceHost = new StackPane(polynomialView);
        workspaceHost.getStyleClass().add("workspace-host");
        shell.setCenter(workspaceHost);
        shell.setBottom(buildStepperFooter());

        scene = new Scene(shell, 1280, 820);
        applyTheme(scene);
        wireAccelerators(scene);

        darkTheme.addListener((obs, oldV, newV) -> applyTheme(scene));
        activeField.addListener((obs, oldV, newV) -> refreshContextStrip());
        varSymbol.addListener((obs, oldV, newV) -> refreshContextStrip());
        polynomialView.polyValid.addListener((obs, oldV, newV) -> updateStepChrome());

        refreshContextStrip();
        updateStepChrome();

        stage.setTitle("GF(2^m) Kriptoloji Çalışma Ortamı");
        stage.setMinWidth(1024);
        stage.setMinHeight(680);
        stage.setScene(scene);
        stage.show();

        List<String> rawArgs = getParameters() != null ? getParameters().getRaw() : List.of();
        String snapshotDir = parseSnapshotArg(rawArgs);
        if (snapshotDir != null) {
            Platform.runLater(() -> captureSnapshots(stage, scene, snapshotDir));
        }
    }

    private HBox buildStepperHeader() {
        Label brand = new Label("GF(2^m)");
        brand.getStyleClass().addAll("app-title", "mono");
        brand.setMinWidth(Region.USE_PREF_SIZE);

        HBox stepsRow = new HBox(6);
        stepsRow.setAlignment(Pos.CENTER_LEFT);
        Step[] all = Step.values();
        for (int i = 0; i < all.length; i++) {
            Step step = all[i];
            Label num = new Label(Integer.toString(step.number));
            num.getStyleClass().add("step-num");
            stepNumBadges.add(num);

            Label lbl = new Label(step.label);
            lbl.setMinWidth(Region.USE_PREF_SIZE);

            HBox content = new HBox(8, num, lbl);
            content.setAlignment(Pos.CENTER_LEFT);

            Button btn = new Button();
            btn.setGraphic(content);
            btn.setMinWidth(Region.USE_PREF_SIZE);
            btn.getStyleClass().add("step-btn");
            btn.setTooltip(new Tooltip("Adım " + step.number + ": " + step.label + " (Ctrl+" + step.number + ")"));
            btn.setOnAction(e -> {
                if (step == Step.POLYNOMIAL) {
                    goToStep(Step.POLYNOMIAL, true);
                } else {
                    confirmAndGo(step, true);
                }
            });
            stepButtons.add(btn);
            stepsRow.getChildren().add(btn);

            if (i < all.length - 1) {
                Region line = new Region();
                line.getStyleClass().add("step-connector");
                stepsRow.getChildren().add(line);
            }
        }

        // Variable notation toggle (x / α)
        ToggleGroup varGroup = new ToggleGroup();
        varXBtn = new ToggleButton("x");
        varXBtn.getStyleClass().add("segmented-btn");
        varXBtn.setToggleGroup(varGroup);
        varXBtn.setSelected(true);
        varXBtn.setOnAction(e -> {
            if (varXBtn.isSelected()) varSymbol.set("x");
            else varXBtn.setSelected(true);
        });

        varAlphaBtn = new ToggleButton("α");
        varAlphaBtn.getStyleClass().add("segmented-btn");
        varAlphaBtn.setToggleGroup(varGroup);
        varAlphaBtn.setOnAction(e -> {
            if (varAlphaBtn.isSelected()) varSymbol.set("\u03B1");
            else varAlphaBtn.setSelected(true);
        });

        HBox varSeg = new HBox(2, varXBtn, varAlphaBtn);
        varSeg.getStyleClass().add("segmented-group");
        Tooltip.install(varSeg, new Tooltip("Değişken sembolü (x veya α)"));

        themeIcon = new SVGPath();
        themeIcon.getStyleClass().add("icon-svg");
        themeBtn = new Button("", themeIcon);
        themeBtn.getStyleClass().add("btn-secondary");
        themeBtn.setMinWidth(Region.USE_PREF_SIZE);
        themeBtn.setTooltip(new Tooltip("Tema Değiştir (Ctrl+T)"));
        themeBtn.setOnAction(e -> darkTheme.set(!darkTheme.get()));
        updateThemeButtonIcon();

        Region spLeft = new Region();
        Region spRight = new Region();
        HBox.setHgrow(spLeft, Priority.ALWAYS);
        HBox.setHgrow(spRight, Priority.ALWAYS);

        HBox header = new HBox(12, brand, spLeft, stepsRow, spRight, varSeg, themeBtn);
        header.setAlignment(Pos.CENTER_LEFT);
        header.getStyleClass().add("stepper-header");
        return header;
    }

    private HBox buildContextStrip() {
        contextFieldLabel = new Label();
        contextFieldLabel.getStyleClass().add("kv-val");

        changePolyBtn = new Button("Polinomu Değiştir");
        changePolyBtn.getStyleClass().add("inline-link-btn");
        changePolyBtn.setMinWidth(Region.USE_PREF_SIZE);
        changePolyBtn.setOnAction(e -> {
            goToStep(Step.POLYNOMIAL, true);
            polynomialView.focusInput();
        });

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        contextStrip = new HBox(12, contextFieldLabel, spacer, changePolyBtn);
        contextStrip.setAlignment(Pos.CENTER_LEFT);
        contextStrip.getStyleClass().add("context-strip");
        return contextStrip;
    }

    private HBox buildStepperFooter() {
        backBtn = new Button();
        backBtn.getStyleClass().add("btn-secondary");
        backBtn.setMinWidth(Region.USE_PREF_SIZE);
        backBtn.setOnAction(e -> onBackClicked());

        stepCounterLabel = new Label();
        stepCounterLabel.getStyleClass().add("muted-text");
        stepCounterLabel.setMinWidth(Region.USE_PREF_SIZE);

        nextBtn = new Button();
        nextBtn.getStyleClass().add("btn-primary");
        nextBtn.setMinWidth(Region.USE_PREF_SIZE);
        nextBtn.setOnAction(e -> onNextClicked());

        Region spL = new Region();
        Region spR = new Region();
        HBox.setHgrow(spL, Priority.ALWAYS);
        HBox.setHgrow(spR, Priority.ALWAYS);

        HBox footer = new HBox(12, backBtn, spL, stepCounterLabel, spR, nextBtn);
        footer.setAlignment(Pos.CENTER_LEFT);
        footer.getStyleClass().add("stepper-footer");
        return footer;
    }

    private void onBackClicked() {
        switch (currentStep) {
            case ELEMENTS -> {
                goToStep(Step.POLYNOMIAL, true);
                polynomialView.focusInput();
            }
            case MULTIPLY -> goToStep(Step.ELEMENTS, true);
            case MATRIX -> goToStep(Step.MULTIPLY, true);
            case POLYNOMIAL -> { }
        }
    }

    private void onNextClicked() {
        switch (currentStep) {
            case POLYNOMIAL -> confirmAndGo(Step.ELEMENTS, true);
            case ELEMENTS -> goToStep(Step.MULTIPLY, true);
            case MULTIPLY -> goToStep(Step.MATRIX, true);
            case MATRIX -> {
                goToStep(Step.POLYNOMIAL, true);
                polynomialView.focusInput();
            }
        }
    }

    void confirmAndGo(Step target, boolean animate) {
        if (!polynomialView.polyValid.get()) {
            return;
        }
        GF2m gf = activeField.get();
        multiplyView.ensureValidDefaultsForField(gf);
        matrixView.ensureValidDefaultsForField(gf);
        goToStep(target, animate);
    }

    void goToStep(Step target, boolean animate) {
        if (target != Step.POLYNOMIAL && !polynomialView.polyValid.get()) {
            return;
        }
        boolean changed = (currentStep != target);
        currentStep = target;
        highestStepReached = Math.max(highestStepReached, target.number);

        Node view = switch (target) {
            case POLYNOMIAL -> polynomialView;
            case ELEMENTS -> elementsView;
            case MULTIPLY -> multiplyView;
            case MATRIX -> matrixView;
        };
        if (changed) {
            workspaceHost.getChildren().setAll(view);
            if (animate) {
                view.setOpacity(0);
                FadeTransition ft = new FadeTransition(Duration.millis(140), view);
                ft.setFromValue(0);
                ft.setToValue(1);
                ft.play();
            } else {
                view.setOpacity(1);
            }
        }
        updateStepChrome();
    }

    void applyActiveField(GF2m gf) {
        polynomialView.setFieldExplicit(gf);
        refreshContextStrip();
        updateStepChrome();
    }

    private void refreshContextStrip() {
        GF2m gf = activeField.get();
        String var = varSymbol.get();
        int gen = gf.findPrimitiveElement();
        String polyText = GF2m.formatPolyStatic(gf.getPoly(), var);
        String primNote = gf.isPrimitive() ? " · İlkel" : "";
        contextFieldLabel.setText(String.format(Locale.ROOT,
            "Aktif Polinom: P(%s) = %s   ·   GF(2^%d) (%,d eleman)   ·   Üreteç g = %s%s",
            var, polyText, gf.getDegree(), gf.getOrder(), gf.formatPoly(gen, var), primNote));
    }

    private void updateStepChrome() {
        boolean valid = polynomialView.polyValid.get();
        boolean showContext = currentStep != Step.POLYNOMIAL;
        contextStrip.setVisible(showContext);
        contextStrip.setManaged(showContext);

        Step[] all = Step.values();
        for (int i = 0; i < all.length; i++) {
            Step s = all[i];
            Button btn = stepButtons.get(i);
            Label badge = stepNumBadges.get(i);

            btn.getStyleClass().removeAll("step-btn-active", "step-btn-done");
            badge.getStyleClass().removeAll("step-num-active", "step-num-done");

            boolean isCurrent = (s == currentStep);
            boolean isDone = valid && s.number < currentStep.number;
            boolean disabled = (s != Step.POLYNOMIAL && !valid);

            btn.setDisable(disabled);
            if (isCurrent) {
                btn.getStyleClass().add("step-btn-active");
                badge.getStyleClass().add("step-num-active");
                badge.setText(Integer.toString(s.number));
            } else if (isDone) {
                btn.getStyleClass().add("step-btn-done");
                badge.getStyleClass().add("step-num-done");
                badge.setText("✓");
            } else {
                badge.setText(Integer.toString(s.number));
            }
        }

        stepCounterLabel.setText("Adım " + currentStep.number + " / 4 · " + currentStep.label);

        nextBtn.getStyleClass().removeAll("btn-primary", "btn-secondary");
        switch (currentStep) {
            case POLYNOMIAL -> {
                backBtn.setVisible(false);
                backBtn.setManaged(false);
                nextBtn.setText("Elemanları Üret ve Devam Et →");
                nextBtn.getStyleClass().add("btn-primary");
                nextBtn.setDisable(!valid);
            }
            case ELEMENTS -> {
                backBtn.setVisible(true);
                backBtn.setManaged(true);
                backBtn.setText("← 1. Polinom");
                nextBtn.setText("İleri: Eleman Çarpımı →");
                nextBtn.getStyleClass().add("btn-primary");
                nextBtn.setDisable(false);
            }
            case MULTIPLY -> {
                backBtn.setVisible(true);
                backBtn.setManaged(true);
                backBtn.setText("← 2. Elemanlar");
                nextBtn.setText("İleri: Matris Çarpımı →");
                nextBtn.getStyleClass().add("btn-primary");
                nextBtn.setDisable(false);
            }
            case MATRIX -> {
                backBtn.setVisible(true);
                backBtn.setManaged(true);
                backBtn.setText("← 3. Eleman Çarpımı");
                nextBtn.setText("Yeni Polinom ile Başla ↺");
                nextBtn.getStyleClass().add("btn-secondary");
                nextBtn.setDisable(false);
            }
        }
    }

    private void applyTheme(Scene s) {
        String paletteUrl = darkTheme.get() ? darkCssUrl : lightCssUrl;
        s.getStylesheets().setAll(paletteUrl, baseCssUrl);
        updateThemeButtonIcon();
    }

    private void updateThemeButtonIcon() {
        if (darkTheme.get()) {
            themeIcon.setContent("M8 1a1 1 0 011 1v1a1 1 0 11-2 0V2a1 1 0 011-1zm0 11a4 4 0 100-8 4 4 0 000 8zm7-4a1 1 0 01-1 1h-1a1 1 0 110-2h1a1 1 0 011 1zM4 8a1 1 0 01-1 1H2a1 1 0 110-2h1a1 1 0 011 1zm9.2-4.2a1 1 0 010 1.4l-.7.7a1 1 0 11-1.4-1.4l.7-.7a1 1 0 011.4 0zM4.9 12.1a1 1 0 010 1.4l-.7.7a1 1 0 11-1.4-1.4l.7-.7a1 1 0 011.4 0zm8.3 2.1a1 1 0 01-1.4 0l-.7-.7a1 1 0 011.4-1.4l.7.7a1 1 0 010 1.4zM4.9 3.9a1 1 0 01-1.4 0l-.7-.7a1 1 0 111.4-1.4l.7.7a1 1 0 010 1.4z");
            themeBtn.setText("Açık");
        } else {
            themeIcon.setContent("M6.2 1.8a6.5 6.5 0 108 8 5.5 5.5 0 01-8-8z");
            themeBtn.setText("Koyu");
        }
    }

    private void wireAccelerators(Scene s) {
        s.getAccelerators().put(
            new KeyCodeCombination(KeyCode.DIGIT1, KeyCombination.CONTROL_DOWN),
            () -> goToStep(Step.POLYNOMIAL, true)
        );
        s.getAccelerators().put(
            new KeyCodeCombination(KeyCode.DIGIT2, KeyCombination.CONTROL_DOWN),
            () -> confirmAndGo(Step.ELEMENTS, true)
        );
        s.getAccelerators().put(
            new KeyCodeCombination(KeyCode.DIGIT3, KeyCombination.CONTROL_DOWN),
            () -> confirmAndGo(Step.MULTIPLY, true)
        );
        s.getAccelerators().put(
            new KeyCodeCombination(KeyCode.DIGIT4, KeyCombination.CONTROL_DOWN),
            () -> confirmAndGo(Step.MATRIX, true)
        );
        s.getAccelerators().put(
            new KeyCodeCombination(KeyCode.T, KeyCombination.CONTROL_DOWN),
            () -> darkTheme.set(!darkTheme.get())
        );
    }

    private static String resourceUrl(String name) {
        return Objects.requireNonNull(GF2mApp.class.getResource(name),
            "Missing stylesheet resource: " + name).toExternalForm();
    }

    private static String parseSnapshotArg(List<String> args) {
        for (int i = 0; i < args.size(); i++) {
            if ("--snapshot-dir".equals(args.get(i)) && i + 1 < args.size()) {
                return args.get(i + 1);
            }
        }
        return null;
    }

    private void captureSnapshots(Stage stage, Scene s, String rawDir) {
        try {
            if (rawDir == null || rawDir.isBlank()) {
                throw new IllegalArgumentException("Snapshot dizini boş olamaz");
            }
            for (int i = 0; i < rawDir.length(); i++) {
                if (rawDir.charAt(i) < 0x20) {
                    throw new IllegalArgumentException("Snapshot yolunda geçersiz kontrol karakteri");
                }
            }
            Path outDir = Path.of(rawDir).toAbsolutePath().normalize();
            if (Files.isSymbolicLink(outDir)) {
                throw new IOException("Sembolik bağ hedeflerine yazılmaz: " + outDir);
            }
            Files.createDirectories(outDir);

            // 0. Step 1: Polynomial selection (AES)
            darkTheme.set(true);
            applyActiveField(GF2m.fromString("x^8 + x^4 + x^3 + x + 1"));
            goToStep(Step.POLYNOMIAL, false);
            renderAndSave(s, outDir.resolve("00-step1-poly-dark.png"));

            // 1. Step 2: Elements view (GF(2^3), select element 7)
            applyActiveField(GF2m.fromString("x^3 + x + 1"));
            confirmAndGo(Step.ELEMENTS, false);
            elementsView.selectElement(7);
            renderAndSave(s, outDir.resolve("01-step2-elements-dark.png"));

            // 2. Step 3: Multiply view (AES 0x11B, 0x57 * 0x83 = 0xC1)
            applyActiveField(GF2m.fromString("x^8 + x^4 + x^3 + x + 1"));
            multiplyView.setInputs("0x57", "0x83");
            confirmAndGo(Step.MULTIPLY, false);
            renderAndSave(s, outDir.resolve("02-step3-multiply-dark.png"));

            // 3. Step 4: Matrix view (AES MixColumns x Week 8 state, inspect C[0,0])
            matrixView.loadAesWeek8Preset();
            matrixView.inspectResultCell(0, 0);
            confirmAndGo(Step.MATRIX, false);
            renderAndSave(s, outDir.resolve("03-step4-matrix-dark.png"));

            // 4. Step 4 in Light theme
            darkTheme.set(false);
            renderAndSave(s, outDir.resolve("04-step4-matrix-light.png"));
        } catch (Exception e) {
            e.printStackTrace(System.err);
        } finally {
            stage.close();
            Platform.exit();
        }
    }

    private static void renderAndSave(Scene s, Path target) throws IOException {
        if (Files.isSymbolicLink(target)) {
            throw new IOException("Sembolik bağ dosyasına yazılmaz: " + target);
        }
        s.getRoot().applyCss();
        s.getRoot().layout();
        WritableImage fxImg = s.snapshot(null);
        int w = (int) fxImg.getWidth();
        int h = (int) fxImg.getHeight();
        if (w <= 0 || h <= 0) {
            throw new IOException("Geçersiz snapshot boyutu: " + w + "x" + h);
        }
        BufferedImage buf = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        PixelReader reader = fxImg.getPixelReader();
        int[] row = new int[w];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                row[x] = reader.getArgb(x, y);
            }
            buf.setRGB(0, y, w, 1, row, 0, w);
        }
        ImageIO.write(buf, "png", target.toFile());
    }
}
