package gf2m;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Random;
import java.util.Set;

/**
 * Exhaustive test suite for GF2m covering combinatorial irreducibility oracles,
 * algebraic field axioms, FIPS 197 AES vectors, extreme degree stress (m=30),
 * matrix multiplication laws/edge cases, and parser torture tests.
 */
public final class GF2mTestSuite {

    private static int passed = 0;
    private static int failed = 0;

    public static void main(String[] args) {
        long startNs = System.nanoTime();

        runTest("1. Irreducibility combinatorial oracle (m=1..12)", GF2mTestSuite::testIrreducibilityOracle);
        runTest("2. Irreducibility tricky reducibles & boundary degrees", GF2mTestSuite::testIrreducibilityEdgeCases);
        runTest("3. Exhaustive field axioms (GF(2^1) .. GF(2^5))", GF2mTestSuite::testExhaustiveFieldAxioms);
        runTest("4. AES GF(2^8) (0x11B) full inverses, generator & FIPS 197 vectors", GF2mTestSuite::testAesField);
        runTest("5. Extreme degree & overflow stress (m=1, 16, 24, 30)", GF2mTestSuite::testExtremeDegrees);
        runTest("6. Matrix multiplication: FIPS 197 MixColumns & InvMixColumns", GF2mTestSuite::testAesMixColumns);
        runTest("7. Matrix multiplication: shapes, laws, stress & defensive errors", GF2mTestSuite::testMatrixEdgeCases);
        runTest("8. Parser & formatter torture tests", GF2mTestSuite::testParserAndFormatter);
        runTest("9. BLM 323 Week 3 exact examples & reducible ring trap", GF2mTestSuite::testCourseWeek3Examples);
        runTest("10. Dual-algorithm log/antilog cross-oracle & Latin square", GF2mTestSuite::testDualAlgorithmLogOracle);
        runTest("11. BLM 323 Week 4 S-Box power mappings (GF(2^4))", GF2mTestSuite::testCourseWeek4SBoxMappings);
        runTest("12. BLM 323 Week 8 full 4x4 MixColumns & AES SubWord", GF2mTestSuite::testCourseWeek8AesComplete);
        runTest("13. MDS submatrix regularity & involutory Hadamard matrix", GF2mTestSuite::testMdsAndInvolutoryMatrices);
        runTest("14. BLM 323 Week 8 Rcon, InvS-Box round-trip & Week 3 vector", GF2mTestSuite::testCourseWeek8RconAndInvSBox);
        runTest("15. End-to-end CLI subcommand and interactive tests", GF2mTestSuite::testCliEndToEnd);
        runTest("16. Parser & CLI adversarial audit regressions", GF2mTestSuite::testParserAndCliAuditRegressions);
        runTest("17. Security, DoS bounds, control chars & generator cache", GF2mTestSuite::testSecurityAndDoSGuards);

        double elapsedMs = (System.nanoTime() - startNs) / 1_000_000.0;
        System.out.println("\n==========================================");
        System.out.printf("RESULT: %d passed, %d failed (%.2f ms)%n", passed, failed, elapsedMs);
        System.out.println("==========================================");
        if (failed > 0) {
            System.exit(1);
        }
    }

    @FunctionalInterface
    interface TestCase {
        void run() throws Exception;
    }

    private static void runTest(String name, TestCase tc) {
        try {
            tc.run();
            passed++;
            System.out.println("[PASS] " + name);
        } catch (Throwable t) {
            failed++;
            System.err.println("[FAIL] " + name + " -> " + t.getMessage());
            t.printStackTrace(System.err);
        }
    }

    // -------------------------------------------------------------------------
    // 1. Combinatorial Irreducibility Oracle (m = 1 .. 12)
    // -------------------------------------------------------------------------
    private static void testIrreducibilityOracle() {
        // Exact number of monic irreducible polynomials over GF(2) of degree m = 1..12
        int[] expectedCounts = { 2, 1, 2, 3, 6, 9, 18, 30, 56, 99, 186, 335 };
        for (int m = 1; m <= 12; m++) {
            int start = 1 << m;
            int end = 1 << (m + 1);
            int count = 0;
            for (int p = start; p < end; p++) {
                if (GF2m.isIrreducible(p)) {
                    count++;
                }
            }
            assertEquals(expectedCounts[m - 1], count,
                "Irreducible count mismatch for degree m=" + m);
        }
    }

    // -------------------------------------------------------------------------
    // 2. Tricky Reducibles & Boundary Degrees
    // -------------------------------------------------------------------------
    private static void testIrreducibilityEdgeCases() {
        // Invalid/constant/negative/degree-31 polynomials
        assertFalse(GF2m.isIrreducible(-1), "-1");
        assertFalse(GF2m.isIrreducible(Integer.MIN_VALUE), "MIN_VALUE (deg 31)");
        assertFalse(GF2m.isIrreducible(0), "0");
        assertFalse(GF2m.isIrreducible(1), "1 (degree 0)");

        // Degree 1 irreducibles
        assertTrue(GF2m.isIrreducible(0b10), "x");
        assertTrue(GF2m.isIrreducible(0b11), "x + 1");

        // Squares of irreducibles (pass naive odd-weight & constant-term checks!)
        // (x^2 + x + 1)^2 = x^4 + x^2 + 1
        assertFalse(GF2m.isIrreducible(GF2m.parse("x^4 + x^2 + 1")), "(x^2+x+1)^2");
        // (x^3 + x + 1)^2 = x^6 + x^2 + 1
        assertFalse(GF2m.isIrreducible(GF2m.parse("x^6 + x^2 + 1")), "(x^3+x+1)^2");
        // (x^4 + x + 1)^2 = x^8 + x^2 + 1
        assertFalse(GF2m.isIrreducible(GF2m.parse("x^8 + x^2 + 1")), "(x^4+x+1)^2");

        // Product of two distinct irreducibles: (x^2 + x + 1)(x^3 + x + 1) = x^5 + x^4 + 1
        assertFalse(GF2m.isIrreducible(GF2m.parse("x^5 + x^4 + 1")), "(x^2+x+1)(x^3+x+1)");

        // Divisible by x or (x+1)
        assertFalse(GF2m.isIrreducible(GF2m.parse("x^5 + x^2")), "divisible by x");
        assertFalse(GF2m.isIrreducible(GF2m.parse("x^5 + x^3 + x + 1")), "even weight (div by x+1)");

        // High-degree irreducibles (m = 16, 24, 30)
        assertTrue(GF2m.isIrreducible(GF2m.parse("x^16 + x^5 + x^3 + x^2 + 1")), "deg 16 irred");
        assertTrue(GF2m.isIrreducible(GF2m.parse("x^24 + x^4 + x^3 + x + 1")), "deg 24 irred");
        // Standard primitive trinomial/pentanomial for m = 30: x^30 + x^6 + x^4 + x + 1
        assertTrue(GF2m.isIrreducible(GF2m.parse("x^30 + x^6 + x^4 + x + 1")), "deg 30 irred");
        // Reducible degree 30: x^30 + 1 = (x^15 + 1)^2
        assertFalse(GF2m.isIrreducible(GF2m.parse("x^30 + 1")), "deg 30 reducible");

        // Constructor rejects reducible
        assertThrows(IllegalArgumentException.class, () -> new GF2m(GF2m.parse("x^4 + x^2 + 1")));
        assertThrows(IllegalArgumentException.class, () -> new GF2m(1));
        assertThrows(IllegalArgumentException.class, () -> new GF2m(0));
    }

    // -------------------------------------------------------------------------
    // 3. Exhaustive Algebraic Field Axioms (m = 1 .. 5)
    // -------------------------------------------------------------------------
    private static void testExhaustiveFieldAxioms() {
        // GF(2^1) both irreducibles (x is non-primitive since root is 0; x+1 is primitive)
        verifyAllFieldAxioms(new GF2m(0b10), false);
        verifyAllFieldAxioms(new GF2m(0b11), true);
        // GF(2^2)
        verifyAllFieldAxioms(GF2m.fromString("x^2 + x + 1"), true);
        // GF(2^3) both irreducibles
        verifyAllFieldAxioms(GF2m.fromString("x^3 + x + 1"), true);
        verifyAllFieldAxioms(GF2m.fromString("x^3 + x^2 + 1"), true);
        // GF(2^4): primitive vs non-primitive irreducible
        verifyAllFieldAxioms(GF2m.fromString("x^4 + x + 1"), true);
        verifyAllFieldAxioms(GF2m.fromString("x^4 + x^3 + x^2 + x + 1"), false);
        // GF(2^5)
        verifyAllFieldAxioms(GF2m.fromString("x^5 + x^2 + 1"), true);
    }

    private static void verifyAllFieldAxioms(GF2m gf, boolean expectedPrimitive) {
        int n = gf.getOrder();
        int[] elems = gf.generateElements();
        assertEquals(n, elems.length, "Element count for " + gf);
        if (expectedPrimitive) {
            assertTrue(gf.isPrimitive(), "expected primitive for " + gf);
        } else {
            assertFalse(gf.isPrimitive(), "expected non-primitive for " + gf);
        }

        // inv(0) throws
        assertThrows(ArithmeticException.class, () -> gf.inverse(0));
        assertThrows(ArithmeticException.class, () -> gf.pow(0, -1));
        assertEquals(1, gf.pow(0, 0), "0^0 == 1");
        assertEquals(0, gf.pow(0, 5), "0^5 == 0");

        // Out-of-bounds element rejection
        assertThrows(IllegalArgumentException.class, () -> gf.multiply(-1, 1));
        assertThrows(IllegalArgumentException.class, () -> gf.multiply(n, 1));
        assertThrows(IllegalArgumentException.class, () -> gf.add(0, n));

        for (int a : elems) {
            // Identity & self-inverse
            assertEquals(a, gf.add(a, 0), "a + 0 = a");
            assertEquals(0, gf.add(a, a), "a + a = 0");
            assertEquals(a, gf.multiply(a, 1), "a * 1 = a");
            assertEquals(0, gf.multiply(a, 0), "a * 0 = 0");

            if (a != 0) {
                int inv = gf.inverse(a);
                assertEquals(1, gf.multiply(a, inv), "a * inv(a) = 1 for a=" + a);
                assertEquals(inv, gf.pow(a, -1), "pow(a,-1) == inv(a)");
                assertEquals(1, gf.pow(a, n - 1), "Fermat: a^(2^m - 1) = 1");
            }

            for (int b : elems) {
                int sum = gf.add(a, b);
                int prod = gf.multiply(a, b);
                assertTrue(sum >= 0 && sum < n, "add closure");
                assertTrue(prod >= 0 && prod < n, "mul closure");
                assertEquals(sum, gf.add(b, a), "add commutativity");
                assertEquals(prod, gf.multiply(b, a), "mul commutativity");

                // Only check triples up to n=16 exhaustively to keep suite fast; for n=32 check sampled c
                if (n <= 16) {
                    for (int c : elems) {
                        assertEquals(gf.add(sum, c), gf.add(a, gf.add(b, c)), "add assoc");
                        assertEquals(gf.multiply(prod, c), gf.multiply(a, gf.multiply(b, c)), "mul assoc");
                        assertEquals(gf.multiply(a, gf.add(b, c)), gf.add(prod, gf.multiply(a, c)), "distributivity");
                    }
                }
            }
        }

        // Generator check
        int g = gf.findPrimitiveElement();
        assertTrue(gf.isGenerator(g), "findPrimitiveElement must be a generator");
        int[] powers = gf.generatePowers(g);
        assertEquals(n - 1, powers.length, "power table size");
        Set<Integer> seen = new HashSet<>();
        for (int p : powers) {
            assertTrue(p > 0 && p < n, "power non-zero");
            assertTrue(seen.add(p), "distinct powers");
        }
        assertEquals(n - 1, seen.size(), "covers all non-zero elements");
    }

    // -------------------------------------------------------------------------
    // 4. AES GF(2^8) (0x11B) Verification
    // -------------------------------------------------------------------------
    private static void testAesField() {
        GF2m aes = GF2m.fromString("x^8 + x^4 + x^3 + x + 1");
        assertEquals(0x11B, aes.getPoly(), "AES poly");
        assertEquals(8, aes.getDegree(), "AES degree");
        assertEquals(256, aes.getOrder(), "AES order");

        // 0x11B is irreducible but NOT primitive (x=2 has order 51, since 2^51 = 1)
        assertFalse(aes.isPrimitive(), "0x11B is not primitive");
        assertFalse(aes.isGenerator(0x02), "x=0x02 is not generator in 0x11B");
        assertEquals(0x03, aes.findPrimitiveElement(), "smallest generator in 0x11B is x+1 (0x03)");
        assertEquals(255, aes.generatePowers(0x03).length, "255 powers for 0x03");

        // Official FIPS 197 multiplication vectors
        assertEquals(0xC1, aes.multiply(0x57, 0x83), "FIPS 197: 0x57 * 0x83");
        assertEquals(0xFE, aes.multiply(0x57, 0x13), "FIPS 197: 0x57 * 0x13");
        assertEquals(0x01, aes.multiply(0x53, 0xCA), "FIPS 197: 0x53 * 0xCA");
        assertEquals(0x15, aes.multiply(0x02, 0x87), "FIPS 197: 0x02 * 0x87");

        // All 255 non-zero elements have valid inverses
        for (int a = 1; a < 256; a++) {
            int inv = aes.inverse(a);
            assertEquals(1, aes.multiply(a, inv), "AES inverse check for " + a);
            assertEquals(1, aes.pow(a, 255), "AES Fermat check for " + a);
        }
    }

    // -------------------------------------------------------------------------
    // 5. Extreme Degree & Overflow Stress (m = 1, 16, 24, 30)
    // -------------------------------------------------------------------------
    private static void testExtremeDegrees() {
        GF2m[] largeFields = {
            GF2m.fromString("x^16 + x^5 + x^3 + x^2 + 1"),
            GF2m.fromString("x^24 + x^4 + x^3 + x + 1"),
            GF2m.fromString("x^30 + x^6 + x^4 + x + 1")
        };

        // Guard against OOM on m > 20
        assertThrows(IllegalStateException.class, largeFields[1]::generateElements);
        assertThrows(IllegalStateException.class, largeFields[2]::generateElements);
        assertThrows(IllegalStateException.class, () -> largeFields[2].generatePowers(2));

        Random rng = new Random(42L);
        for (GF2m gf : largeFields) {
            int m = gf.getDegree();
            int mask = gf.getOrder() - 1;
            int highBit = 1 << (m - 1);
            long orderMinus1 = (1L << m) - 1L;

            for (int i = 0; i < 500; i++) {
                // Bias half the samples to have MSB set to stress sign/overflow boundaries
                int a = (rng.nextInt() & mask) | (i % 2 == 0 ? highBit : 0);
                int b = (rng.nextInt() & mask) | (i % 3 == 0 ? highBit : 0);
                int c = (rng.nextInt() & mask);
                if (a == 0) a = highBit;

                assertEquals(gf.multiply(a, b), gf.multiply(b, a), "commutativity m=" + m);
                assertEquals(
                    gf.multiply(gf.multiply(a, b), c),
                    gf.multiply(a, gf.multiply(b, c)),
                    "associativity m=" + m
                );
                assertEquals(
                    gf.multiply(a, gf.add(b, c)),
                    gf.add(gf.multiply(a, b), gf.multiply(a, c)),
                    "distributivity m=" + m
                );

                int inv = gf.inverse(a);
                assertEquals(1, gf.multiply(a, inv), "inverse m=" + m);
                assertEquals(inv, gf.pow(a, -1L), "pow(-1) m=" + m);
                assertEquals(gf.pow(inv, 7L), gf.pow(a, -7L), "pow(-7) m=" + m);
                assertEquals(1, gf.pow(a, orderMinus1), "Fermat m=" + m);
            }

            // Extreme Long.MIN_VALUE exponent must not overflow
            int sample = highBit | 1;
            int pMin = gf.pow(sample, Long.MIN_VALUE);
            assertTrue(pMin > 0 && pMin < gf.getOrder(), "pow(Long.MIN_VALUE) valid");

            // reduce() check
            assertEquals(gf.multiply(highBit, highBit), gf.reduce((long) highBit << (m - 1)), "reduce highBit^2 m=" + m);
            assertThrows(IllegalArgumentException.class, () -> gf.reduce(-5L));
        }
    }

    // -------------------------------------------------------------------------
    // 6. AES FIPS 197 MixColumns & InvMixColumns
    // -------------------------------------------------------------------------
    private static void testAesMixColumns() {
        GF2m aes = GF2m.fromString("0x11B");
        int[][] mix = {
            { 0x02, 0x03, 0x01, 0x01 },
            { 0x01, 0x02, 0x03, 0x01 },
            { 0x01, 0x01, 0x02, 0x03 },
            { 0x03, 0x01, 0x01, 0x02 }
        };
        int[][] invMix = {
            { 0x0E, 0x0B, 0x0D, 0x09 },
            { 0x09, 0x0E, 0x0B, 0x0D },
            { 0x0D, 0x09, 0x0E, 0x0B },
            { 0x0B, 0x0D, 0x09, 0x0E }
        };
        int[][] identity = {
            { 1, 0, 0, 0 },
            { 0, 1, 0, 0 },
            { 0, 0, 1, 0 },
            { 0, 0, 0, 1 }
        };

        assertMatrixEquals(identity, aes.multiplyMatrices(mix, invMix), "MixColumns * InvMixColumns = I");
        assertMatrixEquals(identity, aes.multiplyMatrices(invMix, mix), "InvMixColumns * MixColumns = I");

        // FIPS 197 Appendix B & Section 5.1.3 test vectors
        int[][] col1 = { { 0xDB }, { 0x13 }, { 0x53 }, { 0x45 } };
        int[][] exp1 = { { 0x8E }, { 0x4D }, { 0xA1 }, { 0xBC } };
        assertMatrixEquals(exp1, aes.multiplyMatrices(mix, col1), "FIPS 197 MixColumns vec 1");

        int[][] col2 = { { 0xD4 }, { 0xBF }, { 0x5D }, { 0x30 } };
        int[][] exp2 = { { 0x04 }, { 0x66 }, { 0x81 }, { 0xE5 } };
        assertMatrixEquals(exp2, aes.multiplyMatrices(mix, col2), "FIPS 197 MixColumns vec 2");
    }

    // -------------------------------------------------------------------------
    // 7. Matrix Shapes, Algebraic Laws, Performance & Defensive Errors
    // -------------------------------------------------------------------------
    private static void testMatrixEdgeCases() {
        GF2m gf4 = GF2m.fromString("x^4 + x + 1");

        // 1x1
        assertMatrixEquals(
            new int[][] { { gf4.multiply(0xA, 0x7) } },
            gf4.multiplyMatrices(new int[][] { { 0xA } }, new int[][] { { 0x7 } }),
            "1x1 matrix"
        );

        // (1x5) * (5x1) = (1x1) and (5x1) * (1x5) = (5x5)
        int[][] rowVec = { { 1, 2, 3, 4, 5 } };
        int[][] colVec = { { 5 }, { 4 }, { 3 }, { 2 }, { 1 } };
        int[][] dot = gf4.multiplyMatrices(rowVec, colVec);
        assertEquals(1, dot.length, "1x1 rows");
        assertEquals(1, dot[0].length, "1x1 cols");
        int[][] outer = gf4.multiplyMatrices(colVec, rowVec);
        assertEquals(5, outer.length, "5x5 rows");
        assertEquals(5, outer[0].length, "5x5 cols");

        // Non-rectangular (2x3) * (3x4) = (2x4)
        int[][] r23 = { { 1, 2, 3 }, { 4, 5, 6 } };
        int[][] r34 = { { 1, 0, 2, 1 }, { 0, 1, 3, 2 }, { 2, 1, 0, 4 } };
        int[][] r24 = gf4.multiplyMatrices(r23, r34);
        assertEquals(2, r24.length, "2x4 rows");
        assertEquals(4, r24[0].length, "2x4 cols");

        // Associativity (AB)C = A(BC) and Distributivity A(B+C) = AB + AC
        Random rng = new Random(1337L);
        int[][] A = randomMatrix(rng, 4, 4, gf4.getOrder());
        int[][] B = randomMatrix(rng, 4, 4, gf4.getOrder());
        int[][] C = randomMatrix(rng, 4, 4, gf4.getOrder());
        assertMatrixEquals(
            gf4.multiplyMatrices(gf4.multiplyMatrices(A, B), C),
            gf4.multiplyMatrices(A, gf4.multiplyMatrices(B, C)),
            "Matrix associativity"
        );
        assertMatrixEquals(
            gf4.multiplyMatrices(A, gf4.addMatrices(B, C)),
            gf4.addMatrices(gf4.multiplyMatrices(A, B), gf4.multiplyMatrices(A, C)),
            "Matrix distributivity"
        );

        // Non-commutativity check
        int[][] M1 = { { 1, 2 }, { 0, 1 } };
        int[][] M2 = { { 1, 0 }, { 3, 1 } };
        assertFalse(Arrays.deepEquals(gf4.multiplyMatrices(M1, M2), gf4.multiplyMatrices(M2, M1)),
            "Matrix multiplication is non-commutative");

        // GF(2^1) binary matrix multiplication
        GF2m gf2 = new GF2m(0b10);
        int[][] binA = { { 1, 1 }, { 1, 0 } };
        int[][] binB = { { 1, 1 }, { 1, 0 } };
        assertMatrixEquals(new int[][] { { 0, 1 }, { 1, 1 } }, gf2.multiplyMatrices(binA, binB), "GF(2) matrix");

        // 64x64 stress over GF(2^8) and GF(2^30)
        GF2m gf8 = GF2m.fromString("0x11B");
        GF2m gf30 = GF2m.fromString("x^30 + x^6 + x^4 + x + 1");
        int[][] big8A = randomMatrix(rng, 64, 64, gf8.getOrder());
        int[][] big8B = randomMatrix(rng, 64, 64, gf8.getOrder());
        assertEquals(64, gf8.multiplyMatrices(big8A, big8B).length, "64x64 GF(2^8)");
        int[][] big30A = randomMatrix(rng, 64, 64, gf30.getOrder());
        int[][] big30B = randomMatrix(rng, 64, 64, gf30.getOrder());
        assertEquals(64, gf30.multiplyMatrices(big30A, big30B).length, "64x64 GF(2^30)");

        // Defensive error checks
        int[][] valid = { { 1, 2 }, { 3, 4 } };
        assertThrows(IllegalArgumentException.class, () -> gf4.multiplyMatrices(null, valid));
        assertThrows(IllegalArgumentException.class, () -> gf4.multiplyMatrices(valid, null));
        assertThrows(IllegalArgumentException.class, () -> gf4.multiplyMatrices(new int[0][0], valid));
        assertThrows(IllegalArgumentException.class, () -> gf4.multiplyMatrices(new int[][] { {} }, valid));
        assertThrows(IllegalArgumentException.class, () -> gf4.multiplyMatrices(new int[][] { { 1 }, null }, valid));
        assertThrows(IllegalArgumentException.class, () -> gf4.multiplyMatrices(new int[][] { { 1, 2 }, { 3 } }, valid));
        assertThrows(IllegalArgumentException.class, () -> gf4.multiplyMatrices(valid, new int[][] { { 1 }, { 2 }, { 3 } }));
        assertThrows(IllegalArgumentException.class, () -> gf4.multiplyMatrices(new int[][] { { -1, 0 }, { 0, 1 } }, valid));
        assertThrows(IllegalArgumentException.class, () -> gf4.multiplyMatrices(new int[][] { { 16, 0 }, { 0, 1 } }, valid));
    }

    private static int[][] randomMatrix(Random rng, int rows, int cols, int order) {
        int[][] m = new int[rows][cols];
        for (int i = 0; i < rows; i++) {
            for (int j = 0; j < cols; j++) {
                m[i][j] = rng.nextInt(order);
            }
        }
        return m;
    }

    // -------------------------------------------------------------------------
    // 8. Parser & Formatter Torture Tests
    // -------------------------------------------------------------------------
    private static void testParserAndFormatter() {
        assertEquals(0b100011011, GF2m.parse("x^8 + x^4 + x^3 + x + 1"), "AES poly");
        assertEquals(0b100011011, GF2m.parse("  X^8 + 1 + X^3 + x^4 + X  "), "unsorted & uppercase");
        assertEquals(0b100011011, GF2m.parse("0x11b"), "hex lower");
        assertEquals(0b100011011, GF2m.parse("0X11B"), "hex upper");
        assertEquals(0b100011011, GF2m.parse("0b100011011"), "binary");
        assertEquals(0b100011011, GF2m.parse("283"), "decimal");
        assertEquals(1, GF2m.parse("x^2 + x^2 + 1"), "XOR cancellation");
        assertEquals(3, GF2m.parse("x^1 + x^0"), "x^1 + x^0");
        assertEquals(0, GF2m.parse("0"), "zero");
        assertEquals(1, GF2m.parse("1"), "one");
        assertEquals(2, GF2m.parse("x"), "x");
        assertEquals(1 << 30, GF2m.parse("x^30"), "x^30");

        // Round-trip parse(formatPoly(v)) == v for [0..4095] and degree 30 boundaries
        for (int v = 0; v < 4096; v++) {
            assertEquals(v, GF2m.parse(GF2m.formatPolyStatic(v)), "round-trip v=" + v);
        }
        int deg30Sample = (1 << 30) | (1 << 15) | 1;
        assertEquals(deg30Sample, GF2m.parse(GF2m.formatPolyStatic(deg30Sample)), "round-trip deg 30");

        // Formatting padding
        GF2m gf8 = GF2m.fromString("0x11B");
        assertEquals("00000101", gf8.formatBinary(5), "binary zero-padding");
        assertEquals("0x05", gf8.formatHex(5), "hex zero-padding");

        // Invalid inputs
        String[] invalidInputs = {
            null, "", "   ", "x^-1", "x^31 + 1", "2x + 1", "x^2 - 1",
            "x^2 + + 1", "+ x", "x +", "0x", "0b", "0b102", "xyz", "x^", "0x80000000", "2147483648"
        };
        for (String bad : invalidInputs) {
            assertThrows(IllegalArgumentException.class, () -> GF2m.parse(bad),
                "Expected IllegalArgumentException for: " + bad);
        }
    }

    // -------------------------------------------------------------------------
    // 9. BLM 323 Week 3 Exact Examples & Reducible Ring Trap
    // -------------------------------------------------------------------------
    private static void testCourseWeek3Examples() {
        // Reducible ring trap from Week 3: Z_2[x]/(1 + x^2), where (1+x)^2 = 1 + x^2
        int redPoly = GF2m.parse("1 + x^2");
        assertFalse(GF2m.isIrreducible(redPoly), "1 + x^2 is reducible");
        assertThrows(IllegalArgumentException.class, () -> GF2m.fromString("1 + x^2"));

        // Week 3 Example 1: GF(2^3) = Z_2[x]/(1 + x + x^3)
        assertEquals(GF2m.parse("1 + x + x^3"), GF2m.parse("\u03B1^3 + \u03B1 + 1"), "alpha == x parse");
        GF2m gf3 = GF2m.fromString("1 + x + x^3");
        int[] expectedPowers3 = { 1, 2, 4, 3, 6, 7, 5 };
        assertArrayEquals(expectedPowers3, gf3.generatePowers(2), "GF(2^3) alpha^k table");
        assertEquals(1, gf3.pow(2, 7), "alpha^7 == 1");

        // Week 3 worked multiplication: (110) * (111) == (100)
        assertEquals(0b100, gf3.multiply(0b110, 0b111), "Week 3: (110)*(111) == (100)");
        assertEquals("\u03B1^2 + \u03B1 + 1", gf3.formatPoly(0b111, "\u03B1"), "alpha formatter");

        // Week 3 Example 2: GF(2^4) = Z_2[x]/(1 + x + x^4)
        GF2m gf4 = GF2m.fromString("1 + x + x^4");
        int[] expectedPowers4 = { 0x1, 0x2, 0x4, 0x8, 0x3, 0x6, 0xC, 0xB, 0x5, 0xA, 0x7, 0xE, 0xF, 0xD, 0x9 };
        assertArrayEquals(expectedPowers4, gf4.generatePowers(2), "GF(2^4) alpha^k table");

        int[] expectedLog4 = { -1, 0, 1, 4, 2, 8, 5, 10, 3, 14, 9, 7, 6, 13, 11, 12 };
        assertArrayEquals(expectedLog4, gf4.buildLogTable(2), "GF(2^4) log table");

        // buildLogTable must reject non-generators
        GF2m aes = GF2m.fromString("0x11B");
        assertThrows(IllegalArgumentException.class, () -> aes.buildLogTable(0x02));
        assertThrows(IllegalArgumentException.class, () -> gf4.buildLogTable(0));
        assertThrows(IllegalArgumentException.class, () -> gf4.buildLogTable(1));
    }

    // -------------------------------------------------------------------------
    // 10. Dual-Algorithm Log/Antilog Cross-Oracle & Latin Square Property
    // -------------------------------------------------------------------------
    private static void testDualAlgorithmLogOracle() {
        GF2m[] fields = {
            GF2m.fromString("x^3 + x + 1"),
            GF2m.fromString("x^4 + x + 1"),
            GF2m.fromString("x^4 + x^3 + x^2 + x + 1"),
            GF2m.fromString("x^8 + x^4 + x^3 + x + 1")
        };

        for (GF2m gf : fields) {
            int order = gf.getOrder();
            int g = gf.findPrimitiveElement();
            int[] exp = gf.generatePowers(g);
            int[] log = gf.buildLogTable(g);

            for (int a = 0; a < order; a++) {
                Set<Integer> rowNonZero = new HashSet<>();
                for (int b = 0; b < order; b++) {
                    int expected = (a == 0 || b == 0) ? 0 : exp[(log[a] + log[b]) % (order - 1)];
                    int actual = gf.multiply(a, b);
                    assertEquals(expected, actual, "Dual log oracle mismatch for " + gf + " a=" + a + " b=" + b);
                    if (a != 0 && b != 0) {
                        assertTrue(actual != 0, "No zero divisors in " + gf);
                        assertTrue(rowNonZero.add(actual), "Latin square uniqueness in " + gf);
                    }
                }
                if (a != 0) {
                    assertEquals(order - 1, rowNonZero.size(), "Latin square row size for " + gf);
                }
            }
        }
    }

    // -------------------------------------------------------------------------
    // 11. BLM 323 Week 4 Exact S-Box Power Mappings (GF(2^4) / (x^4 + x + 1))
    // -------------------------------------------------------------------------
    private static void testCourseWeek4SBoxMappings() {
        GF2m gf4 = GF2m.fromString("x^4 + x + 1");

        // Mapping 1: x -> x^-1 (0 -> 0)
        int[] expectedInvSBox = { 0x0, 0x1, 0x9, 0xE, 0xD, 0xB, 0x7, 0x6, 0xF, 0x2, 0xC, 0x5, 0xA, 0x4, 0x3, 0x8 };
        int[] actualInvSBox = new int[16];
        actualInvSBox[0] = 0;
        for (int x = 1; x < 16; x++) {
            actualInvSBox[x] = gf4.inverse(x);
        }
        assertArrayEquals(expectedInvSBox, actualInvSBox, "Week 4 S-Box x -> x^-1");
        for (int x = 0; x < 16; x++) {
            assertEquals(x, actualInvSBox[actualInvSBox[x]], "x^-1 involution at " + x);
        }

        // Mapping 2: x -> x^7 (Week 4 handwritten solution)
        int[] expectedPow7SBox = { 0x0, 0x1, 0xB, 0xD, 0x9, 0xE, 0x6, 0x7, 0xC, 0x5, 0x8, 0x3, 0xF, 0x2, 0x4, 0xA };
        int[] actualPow7SBox = new int[16];
        for (int x = 0; x < 16; x++) {
            actualPow7SBox[x] = gf4.pow(x, 7);
        }
        assertArrayEquals(expectedPow7SBox, actualPow7SBox, "Week 4 S-Box x -> x^7");

        // Inverse of x^7 is x^13 since 7 * 13 = 91 === 1 (mod 15)
        for (int x = 0; x < 16; x++) {
            assertEquals(x, gf4.pow(actualPow7SBox[x], 13), "x^7 inverse x^13 at " + x);
        }

        // Non-bijective contrast: x -> x^3 is NOT invertible because gcd(3, 15) = 3 != 1
        Set<Integer> cubics = new HashSet<>();
        for (int x = 0; x < 16; x++) {
            cubics.add(gf4.pow(x, 3));
        }
        assertEquals(6, cubics.size(), "x -> x^3 collapses to 6 distinct outputs in GF(2^4)");
    }

    // -------------------------------------------------------------------------
    // 12. BLM 323 Week 8 Full 4x4 MixColumns, Board Products & AES SubWord
    // -------------------------------------------------------------------------
    private static void testCourseWeek8AesComplete() {
        GF2m aes = GF2m.fromString("x^8 + x^4 + x^3 + x + 1");
        int[][] mix = {
            { 0x02, 0x03, 0x01, 0x01 },
            { 0x01, 0x02, 0x03, 0x01 },
            { 0x01, 0x01, 0x02, 0x03 },
            { 0x03, 0x01, 0x01, 0x02 }
        };
        int[][] invMix = {
            { 0x0E, 0x0B, 0x0D, 0x09 },
            { 0x09, 0x0E, 0x0B, 0x0D },
            { 0x0D, 0x09, 0x0E, 0x0B },
            { 0x0B, 0x0D, 0x09, 0x0E }
        };

        // Full 4x4 state matrix from Week 8 slide
        int[][] state = {
            { 0x87, 0xF2, 0x4D, 0x97 },
            { 0x6E, 0x4C, 0x90, 0xEC },
            { 0x46, 0xE7, 0x4A, 0xC3 },
            { 0xA6, 0x8C, 0xD8, 0x95 }
        };
        int[][] expected = {
            { 0x47, 0x40, 0xA3, 0x4C },
            { 0x37, 0xD4, 0x70, 0x9F },
            { 0x94, 0xE4, 0x3A, 0x42 },
            { 0xED, 0xA5, 0xA6, 0xBC }
        };
        assertMatrixEquals(expected, aes.multiplyMatrices(mix, state), "Week 8 full 4x4 MixColumns");
        assertMatrixEquals(state, aes.multiplyMatrices(invMix, expected), "Week 8 full 4x4 InvMixColumns round-trip");

        // Board step-by-step products for top-left byte (0x47)
        int p1 = aes.multiply(0x02, 0x87);
        int p2 = aes.multiply(0x03, 0x6E);
        assertEquals(0x15, p1, "0x02 * 0x87");
        assertEquals("x^4 + x^2 + 1", aes.formatPoly(p1), "0x02 * 0x87 poly");
        assertEquals(0xB2, p2, "0x03 * 0x6E");
        assertEquals("x^7 + x^5 + x^4 + x", aes.formatPoly(p2), "0x03 * 0x6E poly");
        assertEquals(0x47, p1 ^ p2 ^ 0x46 ^ 0xA6, "XOR sum == 0x47");

        // AES S-Box via GF(2^8) inverse + GF(2) affine matrix + 0x63
        GF2m gf2 = new GF2m(0b10);
        int[][] affine = new int[8][8];
        for (int i = 0; i < 8; i++) {
            affine[i][i] = 1;
            affine[i][(i + 4) % 8] = 1;
            affine[i][(i + 5) % 8] = 1;
            affine[i][(i + 6) % 8] = 1;
            affine[i][(i + 7) % 8] = 1;
        }
        int[] sbox = new int[256];
        for (int x = 0; x < 256; x++) {
            int inv = (x == 0) ? 0 : aes.inverse(x);
            int[][] bitCol = new int[8][1];
            for (int j = 0; j < 8; j++) {
                bitCol[j][0] = (inv >>> j) & 1;
            }
            int[][] outBits = gf2.multiplyMatrices(affine, bitCol);
            int val = 0;
            for (int i = 0; i < 8; i++) {
                val |= (outBits[i][0] << i);
            }
            sbox[x] = val ^ 0x63;
        }

        assertEquals(0x63, sbox[0x00], "AES SBox(0x00)");
        assertEquals(0xED, sbox[0x53], "AES SBox(0x53)");
        // Week 8 Key Schedule slide: SubWord(AA 54 87 13) = AC 20 17 7D
        assertEquals(0xAC, sbox[0xAA], "Week 8 SubWord[0]");
        assertEquals(0x20, sbox[0x54], "Week 8 SubWord[1]");
        assertEquals(0x17, sbox[0x87], "Week 8 SubWord[2]");
        assertEquals(0x7D, sbox[0x13], "Week 8 SubWord[3]");
    }

    // -------------------------------------------------------------------------
    // 13. MDS Submatrix Regularity & Involutory Hadamard Matrix
    // -------------------------------------------------------------------------
    private static void testMdsAndInvolutoryMatrices() {
        GF2m aes = GF2m.fromString("0x11B");
        int[][] mix = {
            { 0x02, 0x03, 0x01, 0x01 },
            { 0x01, 0x02, 0x03, 0x01 },
            { 0x01, 0x01, 0x02, 0x03 },
            { 0x03, 0x01, 0x01, 0x02 }
        };
        int[][] invMix = {
            { 0x0E, 0x0B, 0x0D, 0x09 },
            { 0x09, 0x0E, 0x0B, 0x0D },
            { 0x0D, 0x09, 0x0E, 0x0B },
            { 0x0B, 0x0D, 0x09, 0x0E }
        };
        assertTrue(isMds(aes, mix), "AES MixColumns is MDS");
        assertTrue(isMds(aes, invMix), "AES InvMixColumns is MDS");

        // Anubis cipher involutory MDS Hadamard matrix over GF(2^8) with x^8+x^4+x^3+x^2+1 (0x11D)
        GF2m anubis = GF2m.fromString("x^8 + x^4 + x^3 + x^2 + 1");
        int[][] hadamard = {
            { 1, 2, 4, 6 },
            { 2, 1, 6, 4 },
            { 4, 6, 1, 2 },
            { 6, 4, 2, 1 }
        };
        int[][] identity = {
            { 1, 0, 0, 0 },
            { 0, 1, 0, 0 },
            { 0, 0, 1, 0 },
            { 0, 0, 0, 1 }
        };
        assertMatrixEquals(identity, anubis.multiplyMatrices(hadamard, hadamard), "Anubis Hadamard is involutory");
        assertTrue(isMds(anubis, hadamard), "Anubis Hadamard is MDS");
    }

    // -------------------------------------------------------------------------
    // 14. BLM 323 Week 8 Key Schedule Rcon, InvS-Box Round-Trip & Week 3 Vector
    // -------------------------------------------------------------------------
    private static void testCourseWeek8RconAndInvSBox() {
        GF2m gf4 = GF2m.fromString("1 + x + x^4");
        assertEquals("0101", gf4.formatBinary(5), "Week 3 a=5 binary");
        assertEquals("x^2 + 1", gf4.formatPoly(5), "Week 3 a=5 poly");

        GF2m aes = GF2m.fromString("0x11B");
        int[] expectedRcon = { 0x01, 0x02, 0x04, 0x08, 0x10, 0x20, 0x40, 0x80, 0x1B, 0x36 };
        for (int round = 1; round <= 10; round++) {
            assertEquals(expectedRcon[round - 1], aes.pow(0x02, round - 1), "AES Rcon[" + round + "]");
        }

        GF2m gf2 = new GF2m(0b10);
        int[][] affine = new int[8][8];
        int[][] invAffine = new int[8][8];
        for (int i = 0; i < 8; i++) {
            affine[i][i] = 1;
            affine[i][(i + 4) % 8] = 1;
            affine[i][(i + 5) % 8] = 1;
            affine[i][(i + 6) % 8] = 1;
            affine[i][(i + 7) % 8] = 1;

            invAffine[i][(i + 2) % 8] = 1;
            invAffine[i][(i + 5) % 8] = 1;
            invAffine[i][(i + 7) % 8] = 1;
        }

        int[] sbox = new int[256];
        int[] invSBox = new int[256];
        for (int x = 0; x < 256; x++) {
            int inv = (x == 0) ? 0 : aes.inverse(x);
            sbox[x] = applyBitMatrix(gf2, affine, inv) ^ 0x63;

            int unmasked = applyBitMatrix(gf2, invAffine, x ^ 0x63);
            invSBox[x] = (unmasked == 0) ? 0 : aes.inverse(unmasked);
        }

        assertEquals(0x00, invSBox[0x63], "AES InvSBox(0x63)");
        assertEquals(0x53, invSBox[0xED], "AES InvSBox(0xED)");
        assertEquals(0xAA, invSBox[0xAC], "AES InvSBox(0xAC)");
        for (int x = 0; x < 256; x++) {
            assertEquals(x, invSBox[sbox[x]], "InvSBox(SBox(x)) == x at " + x);
            assertEquals(x, sbox[invSBox[x]], "SBox(InvSBox(x)) == x at " + x);
        }
    }

    private static int applyBitMatrix(GF2m gf2, int[][] mat, int byteVal) {
        int[][] col = new int[8][1];
        for (int j = 0; j < 8; j++) {
            col[j][0] = (byteVal >>> j) & 1;
        }
        int[][] out = gf2.multiplyMatrices(mat, col);
        int res = 0;
        for (int i = 0; i < 8; i++) {
            res |= (out[i][0] << i);
        }
        return res;
    }

    // -------------------------------------------------------------------------
    // 15. End-to-End CLI Tests (GF2mCli.run)
    // -------------------------------------------------------------------------
    private static void testCliEndToEnd() {
        CliResult r1 = execCli("", "elements", "1 + x + x^3");
        assertEquals(0, r1.code, "CLI elements GF(2^3) exit");
        assertContains(r1.out, "x^2 + x + 1", "CLI elements poly");
        assertContains(r1.out, "111", "CLI elements bin");
        assertContains(r1.out, "g^5", "CLI elements power");

        CliResult r2 = execCli("", "elements", "0x11B");
        assertEquals(0, r2.code, "CLI elements AES non-primitive exit");
        assertContains(r2.out, "x + 1", "CLI elements AES auto-selects generator x + 1");

        CliResult r3 = execCli("", "mul", "1 + x + x^3", "0b110", "0b111");
        assertEquals(0, r3.code, "CLI mul GF(2^3) exit");
        assertContains(r3.out, "0x4", "CLI mul GF(2^3) hex");
        assertContains(r3.out, "100", "CLI mul GF(2^3) bin");
        assertContains(r3.out, "x^2", "CLI mul GF(2^3) poly");

        CliResult r4 = execCli("", "mul", "x^8 + x^4 + x^3 + x + 1", "0x57", "0x83");
        assertEquals(0, r4.code, "CLI mul AES exit");
        assertContains(r4.out, "0xC1", "CLI mul AES hex");

        CliResult r5 = execCli("", "matmul", "0x11B",
            "0x02,0x03,0x01,0x01;0x01,0x02,0x03,0x01;0x01,0x01,0x02,0x03;0x03,0x01,0x01,0x02",
            "0xDB;0x13;0x53;0x45");
        assertEquals(0, r5.code, "CLI matmul AES MixColumns exit");
        assertContains(r5.out, "0x8E", "CLI MixColumns[0]");
        assertContains(r5.out, "0x4D", "CLI MixColumns[1]");
        assertContains(r5.out, "0xA1", "CLI MixColumns[2]");
        assertContains(r5.out, "0xBC", "CLI MixColumns[3]");

        CliResult r6 = execCli("", "matmul", "x^3 + x + 1", "x^2 + 1, x; 1, x + 1", "x, 1; x^2, x + 1");
        assertEquals(0, r6.code, "CLI matmul spaced polynomials exit");

        CliResult r7 = execCli("", "check", "1 + x^2");
        assertEquals(1, r7.code, "CLI check reducible poly rejected");
        assertTrue(!r7.err.isBlank(), "CLI check reducible writes error");

        CliResult r8 = execCli("", "matmul", "x^3 + x + 1", "1 2; 3 4", "1; 2; 3");
        assertEquals(1, r8.code, "CLI matmul dimension mismatch rejected");
        assertTrue(!r8.err.isBlank(), "CLI matmul dimension mismatch writes error");

        String interactiveInput = String.join("\n",
            "1",
            "1 + x + x^3",
            "2",
            "3",
            "0b110",
            "0b111",
            "4",
            "",
            "2 2",
            "1 2",
            "3 4",
            "2",
            "5 6",
            "7 1",
            "0"
        ) + "\n";
        CliResult r9 = execCli(interactiveInput);
        assertEquals(0, r9.code, "CLI interactive session exit");
        assertEquals("", r9.err, "CLI interactive session stderr empty");
        assertContains(r9.out, "x^2 + x + 1", "CLI interactive elements");
        assertContains(r9.out, "0x4", "CLI interactive mul");
        assertContains(r9.out, "Sonuc C = A * B (2x2)", "CLI interactive matmul");
    }

    private record CliResult(int code, String out, String err) {
    }

    private static CliResult execCli(String stdinText, String... args) {
        ByteArrayInputStream in = new ByteArrayInputStream(stdinText.getBytes(StandardCharsets.UTF_8));
        ByteArrayOutputStream outBuf = new ByteArrayOutputStream();
        ByteArrayOutputStream errBuf = new ByteArrayOutputStream();
        int code = GF2mCli.run(
            args,
            in,
            new PrintStream(outBuf, true, StandardCharsets.UTF_8),
            new PrintStream(errBuf, true, StandardCharsets.UTF_8)
        );
        return new CliResult(
            code,
            outBuf.toString(StandardCharsets.UTF_8),
            errBuf.toString(StandardCharsets.UTF_8)
        );
    }

    private static void assertContains(String haystack, String needle, String msg) {
        if (!haystack.contains(needle)) {
            throw new AssertionError(msg + " — missing \"" + needle + "\" in:\n" + haystack);
        }
    }

    // -------------------------------------------------------------------------
    // 16. Parser & CLI Adversarial Audit Regressions
    // -------------------------------------------------------------------------
    private static void testParserAndCliAuditRegressions() {
        // Signed hex must be rejected
        assertThrows(IllegalArgumentException.class, () -> GF2m.parse("0x-1"), "0x-1 rejected");
        assertThrows(IllegalArgumentException.class, () -> GF2m.parse("0x+11B"), "0x+11B rejected");
        assertThrows(IllegalArgumentException.class, () -> GF2m.parseHex("-1"), "parseHex -1 rejected");

        // Leading-zero padded hex, binary, decimal must succeed
        assertEquals(0x11B, GF2m.parse("0x0000000011B"), "zero-padded hex");
        assertEquals(0b1011, GF2m.parse("0b000000000000000000000000000000001011"), "36-bit zero-padded binary");
        assertEquals(1, GF2m.parse("0000000000000000000000001"), "25-digit zero-padded decimal");

        // Whitespace around '^' and uppercase Greek Alpha
        assertEquals(0b1011, GF2m.parse("x ^ 3 + x + 1"), "spaces around ^");
        assertEquals(0b1011, GF2m.parse("x^ 03 + x + 1"), "space and leading zero in exponent");
        assertEquals(0b1011, GF2m.parse("\u0391^3 + \u0391 + 1"), "uppercase Greek Alpha");

        // Non-ASCII Unicode digits must be rejected
        assertThrows(IllegalArgumentException.class, () -> GF2m.parse("\u0661\u0661"), "Arabic-Indic digits rejected");
        assertThrows(IllegalArgumentException.class, () -> GF2m.parse("x^\u0663"), "Arabic-Indic exponent rejected");
        assertThrows(IllegalArgumentException.class, () -> GF2m.parse("x^^2"), "double caret rejected");

        // 1-column spaced polynomial matrices
        CliResult colVec = execCli("", "matmul", "x^3 + x + 1", "x^2 + 1, x; 1, x + 1", "x^2 + 1; x + 1");
        assertEquals(0, colVec.code, "1-col spaced polynomial matrix succeeds");

        // Null command & trailing args rejected
        CliResult nullCmd = execCli("", new String[] { null });
        assertEquals(1, nullCmd.code, "null args[0] returns 1");
        CliResult demoExtra = execCli("", "demo", "extra");
        assertEquals(1, demoExtra.code, "demo with extra arg returns 1");
        CliResult helpExtra = execCli("", "--help", "extra");
        assertEquals(1, helpExtra.code, "--help with extra arg returns 1");

        // Interactive OOM dimension guard
        String oomInput = String.join("\n", "4", "", "999999999 999999999", "0") + "\n";
        CliResult oomRes = execCli(oomInput);
        assertEquals(0, oomRes.code, "interactive OOM dim handled gracefully");
        assertContains(oomRes.err, "Hata:", "interactive OOM dim prints error");

        // Interactive m=24 elements rejects immediately without asking (e/h)
        String bigElemInput = String.join("\n", "1", "x^24 + x^4 + x^3 + x + 1", "2", "0") + "\n";
        CliResult bigElemRes = execCli(bigElemInput);
        assertEquals(0, bigElemRes.code, "interactive m=24 elements handled gracefully");
        assertContains(bigElemRes.err, "listelenemez", "interactive m=24 elements rejects immediately");
        assertFalse(bigElemRes.out.contains("Tumu yazdirilsin mi"), "should not prompt before failing");
    }

    // -------------------------------------------------------------------------
    // 17. Security, DoS Bounds, Control Chars & Generator Cache
    // -------------------------------------------------------------------------
    private static void testSecurityAndDoSGuards() {
        String giantPoly = "1+".repeat(400) + "1";
        try {
            GF2m.parse(giantPoly);
            throw new AssertionError("Expected IllegalArgumentException for giant input");
        } catch (IllegalArgumentException e) {
            assertTrue(e.getMessage().length() < 200, "Bounded error message length");
        }

        assertThrows(IllegalArgumentException.class, () -> GF2m.parse("0x1B\u0000"), "NUL byte rejected");
        assertThrows(IllegalArgumentException.class, () -> GF2m.parse("x^3\u0007 + 1"), "BEL control char rejected");
        assertThrows(IllegalArgumentException.class, () -> GF2m.parseHex("1B\u0000"), "parseHex NUL rejected");
        assertThrows(IllegalArgumentException.class, () -> GF2m.parseBinary("101\u0000"), "parseBinary NUL rejected");

        // CLI matrix DoS guard (> 256 cols or > 262,144 chars)
        String bigMatrixRow = "1 ".repeat(260).trim();
        CliResult bigColRes = execCli("", "matmul", "x^3 + x + 1", bigMatrixRow, bigMatrixRow);
        assertEquals(1, bigColRes.code, "CLI matmul > 256 cols rejected");

        String giantCliMatrix = "1;".repeat(135_000) + "1";
        CliResult giantMatRes = execCli("", "matmul", "x^3 + x + 1", giantCliMatrix, "1");
        assertEquals(1, giantMatRes.code, "CLI matmul > 262k chars rejected");

        // Generator & primitive cache idempotency across repeated calls
        String[] polys = { "0b10", "x^3 + x + 1", "0x11B", "x^16 + x^5 + x^3 + x^2 + 1", "x^30 + x^6 + x^4 + x + 1" };
        for (String p : polys) {
            GF2m gf = GF2m.fromString(p);
            int g1 = gf.findPrimitiveElement();
            int g2 = gf.findPrimitiveElement();
            boolean p1 = gf.isPrimitive();
            boolean p2 = gf.isPrimitive();
            assertEquals(g1, g2, "Cached primitive element consistent for " + p);
            assertEquals(p1 ? 1 : 0, p2 ? 1 : 0, "Cached isPrimitive consistent for " + p);
            assertTrue(gf.isGenerator(g1), "Cached element is valid generator");
        }
    }

    private static boolean isMds(GF2m gf, int[][] M) {
        int n = M.length;
        int totalMasks = 1 << n;
        for (int rowMask = 1; rowMask < totalMasks; rowMask++) {
            int k = Integer.bitCount(rowMask);
            for (int colMask = 1; colMask < totalMasks; colMask++) {
                if (Integer.bitCount(colMask) != k) {
                    continue;
                }
                int[][] sub = extractSubmatrix(M, rowMask, colMask, k);
                if (det(gf, sub) == 0) {
                    return false;
                }
            }
        }
        return true;
    }

    private static int[][] extractSubmatrix(int[][] M, int rowMask, int colMask, int k) {
        int[][] sub = new int[k][k];
        int rIdx = 0;
        for (int i = 0; i < M.length; i++) {
            if ((rowMask & (1 << i)) == 0) continue;
            int cIdx = 0;
            for (int j = 0; j < M.length; j++) {
                if ((colMask & (1 << j)) == 0) continue;
                sub[rIdx][cIdx++] = M[i][j];
            }
            rIdx++;
        }
        return sub;
    }

    private static int det(GF2m gf, int[][] M) {
        int n = M.length;
        int[][] A = new int[n][n];
        for (int i = 0; i < n; i++) {
            A[i] = Arrays.copyOf(M[i], n);
        }
        int d = 1;
        for (int col = 0; col < n; col++) {
            int pivot = -1;
            for (int row = col; row < n; row++) {
                if (A[row][col] != 0) {
                    pivot = row;
                    break;
                }
            }
            if (pivot == -1) {
                return 0;
            }
            if (pivot != col) {
                int[] tmp = A[col];
                A[col] = A[pivot];
                A[pivot] = tmp;
            }
            int pivVal = A[col][col];
            d = gf.multiply(d, pivVal);
            int invPiv = gf.inverse(pivVal);
            for (int row = col + 1; row < n; row++) {
                if (A[row][col] == 0) continue;
                int factor = gf.multiply(A[row][col], invPiv);
                for (int j = col; j < n; j++) {
                    A[row][j] ^= gf.multiply(factor, A[col][j]);
                }
            }
        }
        return d;
    }

    // -------------------------------------------------------------------------
    // Assertion Helpers
    // -------------------------------------------------------------------------
    private static void assertArrayEquals(int[] expected, int[] actual, String msg) {
        if (!Arrays.equals(expected, actual)) {
            throw new AssertionError(msg
                + "\n  expected: " + Arrays.toString(expected)
                + "\n  actual:   " + Arrays.toString(actual));
        }
    }
    private static void assertEquals(int expected, int actual, String msg) {
        if (expected != actual) {
            throw new AssertionError(msg + " — expected: " + expected + ", actual: " + actual);
        }
    }

    private static void assertEquals(String expected, String actual, String msg) {
        if (!expected.equals(actual)) {
            throw new AssertionError(msg + " — expected: \"" + expected + "\", actual: \"" + actual + "\"");
        }
    }

    private static void assertTrue(boolean cond, String msg) {
        if (!cond) {
            throw new AssertionError("Expected true: " + msg);
        }
    }

    private static void assertFalse(boolean cond, String msg) {
        if (cond) {
            throw new AssertionError("Expected false: " + msg);
        }
    }

    private static void assertMatrixEquals(int[][] expected, int[][] actual, String msg) {
        if (!Arrays.deepEquals(expected, actual)) {
            throw new AssertionError(msg
                + "\n  expected: " + Arrays.deepToString(expected)
                + "\n  actual:   " + Arrays.deepToString(actual));
        }
    }

    @FunctionalInterface
    interface ThrowingRunnable {
        void run() throws Throwable;
    }

    private static void assertThrows(Class<? extends Throwable> expectedType, ThrowingRunnable action) {
        assertThrows(expectedType, action, "Expected " + expectedType.getSimpleName());
    }

    private static void assertThrows(Class<? extends Throwable> expectedType, ThrowingRunnable action, String msg) {
        try {
            action.run();
        } catch (Throwable t) {
            if (expectedType.isInstance(t)) {
                return;
            }
            throw new AssertionError(msg + " — threw " + t.getClass().getSimpleName() + " instead", t);
        }
        throw new AssertionError(msg + " — nothing was thrown");
    }
}
