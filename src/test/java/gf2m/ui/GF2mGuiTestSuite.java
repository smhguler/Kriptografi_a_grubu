package gf2m.ui;

import gf2m.GF2m;
import javafx.application.Platform;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.TableColumn;
import javafx.scene.input.Clipboard;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.stage.Stage;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;

/**
 * Real JavaFX 21 end-to-end automated GUI click, keyboard, staged-flow, validation, race, and DoS test suite.
 * Run via: ./gf2m-gui --self-test
 */
public final class GF2mGuiTestSuite {

    private static int passed = 0;
    private static int failed = 0;
    private static final AtomicReference<Throwable> asyncUncaught = new AtomicReference<>();

    private static GF2mApp app;
    private static Stage stage;

    public static void main(String[] args) throws Exception {
        long startNs = System.nanoTime();
        Thread.setDefaultUncaughtExceptionHandler((t, e) -> asyncUncaught.compareAndSet(null, e));

        CountDownLatch startupLatch = new CountDownLatch(1);
        Platform.startup(() -> {
            Platform.setImplicitExit(false);
            Thread.currentThread().setUncaughtExceptionHandler((t, e) -> asyncUncaught.compareAndSet(null, e));
            startupLatch.countDown();
        });
        assertTrue(startupLatch.await(15, TimeUnit.SECONDS), "JavaFX Platform startup timed out");

        stage = fxCall(() -> {
            app = new GF2mApp();
            Stage s = new Stage();
            app.start(s);
            return s;
        });

        try {
            runTest("1. Step 1 polynomial validation, step-gating, recovery & DoS guards",
                GF2mGuiTestSuite::testStep1ValidationAndGating);
            runTest("2. Sequential 1->2->3->4->1 flow, context strip & field default adaptation",
                GF2mGuiTestSuite::testSequentialStepperFlowAndAdaptation);
            runTest("3. Top stepper clicks, Ctrl+1..4/T shortcuts, x/alpha & Dark/Light theme",
                GF2mGuiTestSuite::testStepperShortcutsVarAndTheme);
            runTest("4. Step 2 ElementsView filter, header sort, Tersine Git, send & CSV cap",
                GF2mGuiTestSuite::testElementsViewInteractions);
            runTest("5. Step 2 ElementsView rapid async field/var switch race test",
                GF2mGuiTestSuite::testElementsAsyncRace);
            runTest("6. Step 3 MultiplyView quick examples, steps, swap, disclosure, history & copy",
                GF2mGuiTestSuite::testMultiplyViewInteractions);
            runTest("7. Step 4 MatrixView spinners, cell validation, presets & recovery",
                GF2mGuiTestSuite::testMatrixViewDimensionsAndValidation);
            runTest("8. Step 4 MatrixView AES/Anubis presets, format switch, cell click & dot-product",
                GF2mGuiTestSuite::testMatrixViewPresetsFormatsAndInspector);
            runTest("9. MatrixView.parseTextBlock valid, 1-col spaced & DoS bounds",
                GF2mGuiTestSuite::testMatrixParseTextBlock);
        } finally {
            fxRun(() -> {
                if (stage != null) stage.close();
            });
            Platform.exit();
        }

        if (asyncUncaught.get() != null) {
            failed++;
            System.err.println("[FAIL] Uncaught async exception on FX/worker thread:");
            asyncUncaught.get().printStackTrace(System.err);
        }

        double elapsedMs = (System.nanoTime() - startNs) / 1_000_000.0;
        System.out.println("\n==========================================");
        System.out.printf("GUI RESULT: %d passed, %d failed (%.2f ms)%n", passed, failed, elapsedMs);
        System.out.println("==========================================");
        System.exit(failed > 0 ? 1 : 0);
    }

    @FunctionalInterface
    interface ThrowingRunnable {
        void run() throws Throwable;
    }

    @FunctionalInterface
    interface ThrowingSupplier<T> {
        T get() throws Throwable;
    }

    private static void runTest(String name, ThrowingRunnable tc) {
        try {
            tc.run();
            if (asyncUncaught.get() != null) {
                throw new AssertionError("Async uncaught exception during " + name, asyncUncaught.getAndSet(null));
            }
            passed++;
            System.out.println("[PASS] " + name);
        } catch (Throwable t) {
            failed++;
            System.err.println("[FAIL] " + name + " -> " + t.getMessage());
            t.printStackTrace(System.err);
        }
    }

    private static void fxRun(ThrowingRunnable action) throws Exception {
        fxCall(() -> {
            action.run();
            return null;
        });
    }

    private static <T> T fxCall(ThrowingSupplier<T> supplier) throws Exception {
        if (Platform.isFxApplicationThread()) {
            try {
                return supplier.get();
            } catch (Throwable t) {
                throw wrap(t);
            }
        }
        CountDownLatch latch = new CountDownLatch(1);
        AtomicReference<T> result = new AtomicReference<>();
        AtomicReference<Throwable> err = new AtomicReference<>();
        Platform.runLater(() -> {
            try {
                result.set(supplier.get());
            } catch (Throwable t) {
                err.set(t);
            } finally {
                latch.countDown();
            }
        });
        if (!latch.await(15, TimeUnit.SECONDS)) {
            throw new AssertionError("FX thread operation timed out after 15s");
        }
        if (err.get() != null) {
            throw wrap(err.get());
        }
        return result.get();
    }

    private static Exception wrap(Throwable t) {
        return (t instanceof Exception e) ? e : new RuntimeException(t);
    }

    private static void waitUntil(long timeoutMs, BooleanSupplier fxCondition, String desc) throws Exception {
        long deadline = System.currentTimeMillis() + timeoutMs;
        while (System.currentTimeMillis() < deadline) {
            if (fxCall(fxCondition::getAsBoolean)) {
                return;
            }
            Thread.sleep(25);
        }
        throw new AssertionError("Timed out waiting for: " + desc);
    }

    private static void fireCtrlKey(Scene s, KeyCode code) {
        KeyEvent ev = new KeyEvent(KeyEvent.KEY_PRESSED, "", "", code, false, true, false, false);
        s.getRoot().fireEvent(ev);
    }

    private static void fireMouseClick(Node n) {
        n.fireEvent(new MouseEvent(MouseEvent.MOUSE_CLICKED, 4, 4, 4, 4,
            MouseButton.PRIMARY, 1, false, false, false, false, true, false, false, true, false, true, null));
    }

    private static void fireMouseEnter(Node n) {
        n.fireEvent(new MouseEvent(MouseEvent.MOUSE_ENTERED, 4, 4, 4, 4,
            MouseButton.NONE, 0, false, false, false, false, false, false, false, false, false, true, null));
    }

    // -------------------------------------------------------------------------
    // Tests 1-9
    // -------------------------------------------------------------------------

    private static void testStep1ValidationAndGating() throws Exception {
        fxRun(() -> {
            // Starts cleanly on Step 1 (Polinom)
            assertEquals(GF2mApp.Step.POLYNOMIAL, app.currentStep, "Starts on Step 1");
            assertEquals(app.polynomialView, app.workspaceHost.getChildren().get(0), "Step 1 view mounted");
            assertFalse(app.contextStrip.isVisible(), "Context strip hidden on Step 1");
            assertFalse(app.backBtn.isVisible(), "Back button hidden on Step 1");
            assertFalse(app.nextBtn.isDisable(), "Next enabled with valid default P(x)");
            assertEquals(0xB, app.activeField.get().getPoly(), "Initial P(x) = GF(2^3)");

            // Valid custom AES polynomial
            app.polynomialView.polyInput.setText("0x11B");
            assertEquals(0x11B, app.activeField.get().getPoly(), "Parsed 0x11B");
            assertTrue(app.polynomialView.polyValid.get(), "0x11B valid");
            assertTrue(app.polynomialView.metaOrder.getText().contains("256"), "Order 256");

            // Reducible polynomial MUST disable Steps 2-4 and nextBtn
            app.polynomialView.polyInput.setText("x^4 + x^2 + 1");
            assertFalse(app.polynomialView.polyValid.get(), "Reducible invalid");
            assertTrue(app.nextBtn.isDisable(), "Next disabled on reducible");
            assertTrue(app.stepButtons.get(1).isDisable(), "Step 2 disabled on reducible");
            assertTrue(app.stepButtons.get(2).isDisable(), "Step 3 disabled on reducible");
            assertTrue(app.stepButtons.get(3).isDisable(), "Step 4 disabled on reducible");
            assertTrue(app.polynomialView.statusPill.getStyleClass().contains("status-err"), "Status pill error");

            // Ctrl+2 must be blocked while Step 1 is invalid
            fireCtrlKey(app.scene, KeyCode.DIGIT2);
            assertEquals(GF2mApp.Step.POLYNOMIAL, app.currentStep, "Blocked from advancing while invalid");

            // Regression: re-typing the SAME active polynomial (0x11B) restores valid state
            app.polynomialView.polyInput.setText("0x11B");
            assertTrue(app.polynomialView.polyValid.get(), "Same-poly recovery valid");
            assertFalse(app.nextBtn.isDisable(), "Next re-enabled");
            assertFalse(app.stepButtons.get(1).isDisable(), "Step 2 re-enabled");
            assertTrue(app.polynomialView.statusPill.getStyleClass().contains("status-ok"), "Status pill ok");

            // Giant input rejected + clicking same preset restores valid state
            app.polynomialView.polyInput.setText("1+".repeat(350) + "1");
            assertFalse(app.polynomialView.polyValid.get(), "Giant input rejected");
            app.polynomialView.presetButtons.get(2).fire(); // AES 0x11B
            assertTrue(app.polynomialView.polyValid.get(), "Preset click recovers valid");

            // Reset to GF(2^3)
            app.polynomialView.presetButtons.get(0).fire();
            assertEquals(0xB, app.activeField.get().getPoly(), "Reset to GF(2^3)");
        });
    }

    private static void testSequentialStepperFlowAndAdaptation() throws Exception {
        fxRun(() -> {
            // Walk 1 -> 2 -> 3 -> 4 -> 1 via footer buttons
            app.polynomialView.presetButtons.get(2).fire(); // AES 0x11B
            app.nextBtn.fire(); // 1 -> 2
            assertEquals(GF2mApp.Step.ELEMENTS, app.currentStep, "Footer next -> Step 2");
            assertTrue(app.contextStrip.isVisible(), "Context strip visible on Step 2");
            assertTrue(app.contextFieldLabel.getText().contains("GF(2^8)"), "Context strip shows GF(2^8)");

            app.nextBtn.fire(); // 2 -> 3
            assertEquals(GF2mApp.Step.MULTIPLY, app.currentStep, "Footer next -> Step 3");
            app.multiplyView.setInputs("0x57", "0x83"); // valid in GF(2^8), out of range for GF(2^1)

            app.nextBtn.fire(); // 3 -> 4
            assertEquals(GF2mApp.Step.MATRIX, app.currentStep, "Footer next -> Step 4");
            app.matrixView.loadAesWeek8Preset(); // 4x4 with 0x87 etc., out of range for GF(2^1)

            // Step 4 next returns to Step 1 ("Yeni Polinom ile Başla")
            app.nextBtn.fire(); // 4 -> 1
            assertEquals(GF2mApp.Step.POLYNOMIAL, app.currentStep, "Step 4 next -> Step 1");
            assertFalse(app.contextStrip.isVisible(), "Context strip hidden back on Step 1");

            // Switch to tiny GF(2^1) (x + 1) and proceed -> out-of-range inputs in Steps 3 & 4 auto-adapt!
            app.polynomialView.polyInput.setText("x + 1");
            app.nextBtn.fire(); // 1 -> 2 (confirms field & adapts Steps 3 & 4)
            assertEquals(GF2mApp.Step.ELEMENTS, app.currentStep, "Advanced with GF(2^1)");
            app.nextBtn.fire(); // 2 -> 3
            assertTrue(app.multiplyView.lastProd >= 0, "MultiplyView auto-adapted cleanly for GF(2^1)");
            assertFalse(app.multiplyView.errorBanner.isVisible(), "No stale error banner in Step 3");
            app.nextBtn.fire(); // 3 -> 4
            assertTrue(app.matrixView.lastC != null, "MatrixView auto-adapted cleanly for GF(2^1)");

            // Test back navigation & Polinomu Degistir button
            app.backBtn.fire(); // 4 -> 3
            assertEquals(GF2mApp.Step.MULTIPLY, app.currentStep, "Back -> Step 3");
            app.changePolyBtn.fire(); // jump -> Step 1
            assertEquals(GF2mApp.Step.POLYNOMIAL, app.currentStep, "Polinomu Degistir -> Step 1");

            // Restore GF(2^3)
            app.polynomialView.presetButtons.get(0).fire();
        });
    }

    private static void testStepperShortcutsVarAndTheme() throws Exception {
        fxRun(() -> {
            // Direct top stepper clicks
            app.stepButtons.get(1).fire();
            assertEquals(GF2mApp.Step.ELEMENTS, app.currentStep, "Stepper click -> 2");
            app.stepButtons.get(2).fire();
            assertEquals(GF2mApp.Step.MULTIPLY, app.currentStep, "Stepper click -> 3");
            app.stepButtons.get(3).fire();
            assertEquals(GF2mApp.Step.MATRIX, app.currentStep, "Stepper click -> 4");
            app.stepButtons.get(0).fire();
            assertEquals(GF2mApp.Step.POLYNOMIAL, app.currentStep, "Stepper click -> 1");

            // Keyboard shortcuts Ctrl+2/3/4/1
            fireCtrlKey(app.scene, KeyCode.DIGIT2);
            assertEquals(GF2mApp.Step.ELEMENTS, app.currentStep, "Ctrl+2");
            fireCtrlKey(app.scene, KeyCode.DIGIT3);
            assertEquals(GF2mApp.Step.MULTIPLY, app.currentStep, "Ctrl+3");
            fireCtrlKey(app.scene, KeyCode.DIGIT4);
            assertEquals(GF2mApp.Step.MATRIX, app.currentStep, "Ctrl+4");
            fireCtrlKey(app.scene, KeyCode.DIGIT1);
            assertEquals(GF2mApp.Step.POLYNOMIAL, app.currentStep, "Ctrl+1");

            // x/alpha toggle updates polyInput cleanly and does NOT wipe half-typed invalid edit
            app.varAlphaBtn.fire();
            assertEquals("\u03B1", app.varSymbol.get(), "varSymbol alpha");
            assertTrue(app.polynomialView.polyInput.getText().contains("\u03B1"), "Step 1 poly uses alpha");
            app.polynomialView.polyInput.setText("wip_bad");
            app.varXBtn.fire();
            assertEquals("wip_bad", app.polynomialView.polyInput.getText(), "Invalid WIP preserved on var toggle");
            app.polynomialView.presetButtons.get(0).fire();

            // Theme toggle button & Ctrl+T
            app.themeBtn.fire();
            assertFalse(app.darkTheme.get(), "Light theme active");
            assertTrue(app.scene.getStylesheets().get(0).contains("theme-light.css"), "Light CSS loaded");
            fireCtrlKey(app.scene, KeyCode.T);
            assertTrue(app.darkTheme.get(), "Ctrl+T restored dark theme");
            assertTrue(app.scene.getStylesheets().get(0).contains("theme-dark.css"), "Dark CSS loaded");
        });
    }

    private static void testElementsViewInteractions() throws Exception {
        fxRun(() -> {
            app.applyActiveField(GF2m.fromString("0x11B"));
            app.confirmAndGo(GF2mApp.Step.ELEMENTS, false);
            assertEquals(256, app.elementsView.masterRows.size(), "256 rows in AES");

            // P0 REGRESSION: Sort every column header without UnsupportedOperationException
            for (TableColumn<ElementsView.ElementRow, ?> col : app.elementsView.table.getColumns()) {
                app.elementsView.table.getSortOrder().setAll(col);
                col.setSortType(TableColumn.SortType.DESCENDING);
                app.elementsView.table.sort();
            }
            app.elementsView.table.getSortOrder().clear();

            // Filter by hex and test Tersine Git clearing filter when inverse is hidden
            app.elementsView.filterField.setText("0x57");
            assertEquals(1, app.elementsView.sortedRows.size(), "Filtered to 0x57");
            app.elementsView.table.getSelectionModel().select(0);
            app.elementsView.jumpInvBtn.fire();
            assertEquals("", app.elementsView.filterField.getText(), "Tersine Git clears filter");
            assertEquals("0xBF", app.elementsView.inspHeader.getText(), "Jumped to inverse 0xBF");

            // Send a & b from Step 2 -> jumps to Step 3
            app.elementsView.selectElement(0x57);
            app.elementsView.sendABtn.fire();
            assertEquals(GF2mApp.Step.MULTIPLY, app.currentStep, "a'ya Gonder -> Step 3");
            assertEquals("0x57", app.multiplyView.fieldA.getText(), "fieldA == 0x57");

            app.goToStep(GF2mApp.Step.ELEMENTS, false);
            app.elementsView.selectElement(0x83);
            app.elementsView.sendBBtn.fire();
            assertEquals("0x83", app.multiplyView.fieldB.getText(), "fieldB == 0x83");
            assertEquals(0xC1, app.multiplyView.lastProd, "0x57 * 0x83 = 0xC1");

            // CSV Kopyala on GF(2^3)
            app.applyActiveField(GF2m.fromString("x^3 + x + 1"));
            app.confirmAndGo(GF2mApp.Step.ELEMENTS, false);
            app.elementsView.copyCsvBtn.fire();
            assertEquals("Kopyalandı ✓", app.elementsView.copyCsvBtn.getText(), "CSV copied");
            String csv = Clipboard.getSystemClipboard().getString();
            assertTrue(csv.startsWith("Index,Binary,Hex,Polynomial,Power\n"), "CSV header");
            assertEquals(9, csv.stripTrailing().split("\n").length, "CSV 1 header + 8 rows");

            // High-degree m = 24 protection & recovery
            app.applyActiveField(GF2m.fromString("x^24 + x^4 + x^3 + x + 1"));
            assertFalse(app.elementsView.table.isVisible(), "m=24 hides table");
            assertTrue(app.elementsView.emptyOverlay.isVisible(), "m=24 shows emptyOverlay");
            assertTrue(app.elementsView.copyCsvBtn.isDisable(), "m=24 disables CSV");

            app.applyActiveField(GF2m.fromString("x^3 + x + 1"));
            assertTrue(app.elementsView.table.isVisible(), "GF(2^3) recovers table");
            assertEquals(8, app.elementsView.masterRows.size(), "GF(2^3) 8 rows recovered");
        });

        // CSV clipboard OOM guard on GF(2^16)
        fxRun(() -> app.applyActiveField(GF2m.fromString("x^16 + x^5 + x^3 + x^2 + 1")));
        waitUntil(10_000, () -> app.elementsView.masterRows.size() == 65_536
            && !app.elementsView.progressBar.isVisible(), "GF(2^16) loaded for CSV cap check");
        fxRun(() -> {
            app.elementsView.copyCsvBtn.fire();
            assertEquals("En fazla 16.384 satır", app.elementsView.copyCsvBtn.getText(), "CSV cap guard triggered");
            app.applyActiveField(GF2m.fromString("x^3 + x + 1"));
        });
    }

    private static void testElementsAsyncRace() throws Exception {
        fxRun(() -> {
            app.goToStep(GF2mApp.Step.ELEMENTS, false);
            app.applyActiveField(GF2m.fromString("x^16 + x^5 + x^3 + x^2 + 1"));
            app.applyActiveField(GF2m.fromString("x^3 + x + 1"));
            app.applyActiveField(GF2m.fromString("x^16 + x^5 + x^3 + x^2 + 1"));
            app.varAlphaBtn.fire();
            app.applyActiveField(GF2m.fromString("x^4 + x + 1"));
            app.varXBtn.fire();
        });
        waitUntil(5_000, () -> !app.elementsView.progressBar.isVisible()
            && app.elementsView.masterRows.size() == 16, "Rapid switch settled cleanly on GF(2^4)");
        fxRun(() -> {
            assertEquals("16 eleman", app.elementsView.countLabel.getText(), "Count accurate after race");
            assertTrue(app.elementsView.table.isVisible(), "Table visible after race");
        });
    }

    private static void testMultiplyViewInteractions() throws Exception {
        fxRun(() -> {
            app.goToStep(GF2mApp.Step.MULTIPLY, false);
            app.multiplyView.clearHistory();

            app.multiplyView.quickMenu.getItems().get(0).fire();
            assertEquals(0b100, app.multiplyView.lastProd, "Week 3 (110)*(111) == 100");
            app.multiplyView.quickMenu.getItems().get(1).fire();
            assertEquals(0xC1, app.multiplyView.lastProd, "AES 0x57*0x83 == 0xC1");
            assertEquals(8, app.multiplyView.stepRows.size(), "AES Shift-XOR 8 steps");
            assertTrue(app.multiplyView.stepRows.get(7).accAfter.startsWith("0xC1"), "Final step matches 0xC1");

            // Disclosure toggle for a^b & inverses
            assertFalse(app.multiplyView.resExtras.isVisible(), "Extras collapsed by default");
            app.multiplyView.extrasToggleBtn.fire();
            assertTrue(app.multiplyView.resExtras.isVisible(), "Extras expanded on click");
            assertTrue(app.multiplyView.resExtras.getText().contains("a⁻¹ = 0xBF"), "Inverse shown");
            app.multiplyView.extrasToggleBtn.fire();
            assertFalse(app.multiplyView.resExtras.isVisible(), "Extras collapsed again");

            // Swap
            app.multiplyView.swapBtn.fire();
            assertEquals("0x83", app.multiplyView.fieldA.getText(), "Swap moved b->a");
            assertEquals("0x57", app.multiplyView.fieldB.getText(), "Swap moved a->b");
            assertEquals(0xC1, app.multiplyView.lastProd, "Commutative after swap");

            // Invalid input error & recovery
            app.multiplyView.fieldA.setText("bad_poly");
            assertTrue(app.multiplyView.errorBanner.isVisible(), "Error banner visible");
            assertTrue(app.multiplyView.copyResultBtn.isDisable(), "Copy disabled on error");
            app.multiplyView.fieldA.setText("0x57");
            assertFalse(app.multiplyView.errorBanner.isVisible(), "Error banner cleared");

            // History replay
            assertTrue(app.multiplyView.historyItems.size() >= 2, "History recorded entries");
            app.multiplyView.historyMenu.getItems().stream()
                .filter(mi -> mi.getText().contains("GF(2^3)"))
                .findFirst().orElseThrow().fire();
            assertEquals(0xB, app.activeField.get().getPoly(), "History replay switched to GF(2^3)");
            assertEquals(0b100, app.multiplyView.lastProd, "History replay restored product");

            app.multiplyView.copyResultBtn.fire();
            assertEquals("Kopyalandı ✓", app.multiplyView.copyResultBtn.getText(), "Multiply copy feedback");
        });
    }

    private static void testMatrixViewDimensionsAndValidation() throws Exception {
        fxRun(() -> {
            app.goToStep(GF2mApp.Step.MATRIX, false);
            app.matrixView.presetsMenu.getItems().get(3).fire(); // GF(2^3) 2x2

            String a00 = app.matrixView.cellsA[0][0].getText();
            app.matrixView.rowsASpin.increment();
            app.matrixView.colsASpin.increment();
            assertEquals("3", app.matrixView.rowsBStatic.getText(), "B rows synced to A cols = 3");
            app.matrixView.colsBSpin.increment();
            assertEquals(3, app.matrixView.cellsC.length, "C rows 3");
            assertEquals(3, app.matrixView.cellsC[0].length, "C cols 3");
            assertEquals(a00, app.matrixView.cellsA[0][0].getText(), "Existing cell preserved");

            app.matrixView.cellsA[0][0].setText("0xFF");
            assertTrue(app.matrixView.cellsA[0][0].getStyleClass().contains("matrix-cell-error"), "Out-of-range error");
            assertTrue(app.matrixView.copyResultBtn.isDisable(), "Copy disabled on matrix error");
            app.matrixView.cellsA[0][0].setText("0x5");
            assertFalse(app.matrixView.cellsA[0][0].getStyleClass().contains("matrix-cell-error"), "Error cleared");

            app.matrixView.loadIdentityB();
            assertMatrixEquals(app.matrixView.lastA, app.matrixView.lastC, "A * I == A");
            app.matrixView.fillZeros();
            assertEquals(0, app.matrixView.lastC[0][0], "0 * 0 == 0");
            app.matrixView.fillRandom();
            assertTrue(app.matrixView.lastC != null, "Random computed");
        });
    }

    private static void testMatrixViewPresetsFormatsAndInspector() throws Exception {
        fxRun(() -> {
            app.goToStep(GF2mApp.Step.MATRIX, false);

            app.matrixView.presetsMenu.getItems().get(0).fire(); // AES Week 8
            assertEquals(0x11B, app.activeField.get().getPoly(), "AES Week 8 synced active P(x)");
            assertTrue(app.contextFieldLabel.getText().contains("GF(2^8)"), "Context strip shows GF(2^8)");
            assertEquals(0x47, app.matrixView.lastC[0][0], "AES C[0,0] == 0x47");
            assertEquals(0xED, app.matrixView.lastC[3][0], "AES C[3,0] == 0xED");

            app.matrixView.formatButtons.get(1).fire();
            assertEquals("x^6 + x^2 + x + 1", app.matrixView.cellsC[0][0].getText(), "Format Polinom");
            app.matrixView.formatButtons.get(2).fire();
            assertEquals("71", app.matrixView.cellsC[0][0].getText(), "Format Ondalik");
            app.matrixView.formatButtons.get(3).fire();
            assertEquals("01000111", app.matrixView.cellsC[0][0].getText(), "Format Bin");
            app.matrixView.formatButtons.get(0).fire();
            assertEquals("0x47", app.matrixView.cellsC[0][0].getText(), "Format Hex");

            fireMouseClick(app.matrixView.cellsC[2][1]);
            assertTrue(app.matrixView.cellsC[2][1].getStyleClass().contains("matrix-cell-active"), "Clicked C[2,1] active");
            assertTrue(app.matrixView.cellsA[2][0].getStyleClass().contains("matrix-cell-highlight"), "Row 2 highlighted");
            assertTrue(app.matrixView.cellsB[0][1].getStyleClass().contains("matrix-cell-highlight"), "Col 1 highlighted");
            assertTrue(app.matrixView.traceTitleLabel.getText().contains("C[3,2]"), "Trace title C[3,2]");

            fireMouseEnter(app.matrixView.cellsC[0][3]);
            assertTrue(app.matrixView.traceTitleLabel.getText().contains("C[1,4]"), "Hover updates trace C[1,4]");

            app.matrixView.presetsMenu.getItems().get(1).fire(); // Mix * InvMix = I
            for (int i = 0; i < 4; i++) {
                for (int j = 0; j < 4; j++) {
                    assertEquals(i == j ? 1 : 0, app.matrixView.lastC[i][j], "Mix * InvMix = I");
                }
            }

            app.matrixView.presetsMenu.getItems().get(2).fire(); // Anubis 0x11D
            assertEquals(0x11D, app.activeField.get().getPoly(), "Anubis synced active P(x) to 0x11D");
            for (int i = 0; i < 4; i++) {
                for (int j = 0; j < 4; j++) {
                    assertEquals(i == j ? 1 : 0, app.matrixView.lastC[i][j], "Anubis M*M = I");
                }
            }

            app.matrixView.copyResultBtn.fire();
            assertEquals("Kopyalandı ✓", app.matrixView.copyResultBtn.getText(), "Matrix copy feedback");
        });
    }

    private static void testMatrixParseTextBlock() {
        String[][] p1 = MatrixView.parseTextBlock("0x02, 0x03\n0x01, 0x02");
        assertEquals(2, p1.length, "2 rows");
        assertEquals("0x03", p1[0][1], "cell [0,1]");

        String[][] pCol = MatrixView.parseTextBlock("x^2 + 1\nx + 1");
        assertEquals(2, pCol.length, "1-col 2 rows");
        assertEquals(1, pCol[0].length, "1-col width");
        assertEquals("x^2 + 1", pCol[0][0], "1-col poly preserved");

        assertThrows(IllegalArgumentException.class, () -> MatrixView.parseTextBlock(null));
        assertThrows(IllegalArgumentException.class, () -> MatrixView.parseTextBlock("   "));
        assertThrows(IllegalArgumentException.class, () -> MatrixView.parseTextBlock("1, 2\n3"));
        assertThrows(IllegalArgumentException.class, () -> MatrixView.parseTextBlock("1, , 2"));
        assertThrows(IllegalArgumentException.class, () -> MatrixView.parseTextBlock("1;".repeat(15)));
        assertThrows(IllegalArgumentException.class, () -> MatrixView.parseTextBlock("1 ".repeat(15).trim()));
        assertThrows(IllegalArgumentException.class, () -> MatrixView.parseTextBlock("1 ".repeat(10_000)));
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------
    private static void assertEquals(int expected, int actual, String msg) {
        if (expected != actual) throw new AssertionError(msg + " — expected: " + expected + ", actual: " + actual);
    }

    private static void assertEquals(Object expected, Object actual, String msg) {
        if (!expected.equals(actual)) throw new AssertionError(msg + " — expected: " + expected + ", actual: " + actual);
    }

    private static void assertTrue(boolean cond, String msg) {
        if (!cond) throw new AssertionError("Expected true: " + msg);
    }

    private static void assertFalse(boolean cond, String msg) {
        if (cond) throw new AssertionError("Expected false: " + msg);
    }

    private static void assertMatrixEquals(int[][] expected, int[][] actual, String msg) {
        if (!java.util.Arrays.deepEquals(expected, actual)) throw new AssertionError(msg);
    }

    private static void assertThrows(Class<? extends Throwable> type, ThrowingRunnable action) {
        try {
            action.run();
        } catch (Throwable t) {
            if (type.isInstance(t)) return;
            throw new AssertionError("Expected " + type.getSimpleName() + ", threw " + t.getClass().getSimpleName(), t);
        }
        throw new AssertionError("Expected " + type.getSimpleName() + " — nothing thrown");
    }
}
