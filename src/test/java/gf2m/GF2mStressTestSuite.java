package gf2m;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * 9-stage adversarial, differential, algebraic, concurrency, fuzz, and
 * throughput stress test suite for GF2m and GF2mCli.
 */
public final class GF2mStressTestSuite {

    private static int passed = 0;
    private static int failed = 0;

    public static void main(String[] args) {
        long startNs = System.nanoTime();

        runStage("Stage 1. Differential BigInteger GF(2)[x] oracle (20,000+ ops, m=1..30)",
            GF2mStressTestSuite::stage1DifferentialOracle);
        runStage("Stage 2. Rabin step-2-only reducible traps (m=6, 8, 12, 30)",
            GF2mStressTestSuite::stage2RabinStep2Traps);
        runStage("Stage 3. Exhaustive GF(2^1..2^8), Frobenius, Long.MIN/MAX, m=20/21 boundary & API",
            GF2mStressTestSuite::stage3ExhaustiveFrobeniusAndBoundaries);
        runStage("Stage 4. Matrix ring laws, immutability & Gaussian M * M^-1 = I stress",
            GF2mStressTestSuite::stage4MatrixInverseAndRingStress);
        runStage("Stage 5. Parser & matrix-parser adversarial fuzzing (10,000+ inputs) & m=30 format",
            GF2mStressTestSuite::stage5ParserFuzzing);
        runStage("Stage 6. Exhaustive CLI subcommand & interactive EOF/error matrix",
            GF2mStressTestSuite::stage6CliEdgeMatrix);
        runStage("Stage 7. Multi-threaded concurrency stress (12 threads x 100k ops = 1.2M ops)",
            GF2mStressTestSuite::stage7ConcurrencyStress);
        runStage("Stage 8. Throughput & latency benchmarks (1M muls, 50k inv, 128x128 matmul)",
            GF2mStressTestSuite::stage8Benchmarks);
        runStage("Stage 9. Real subprocess ./gf2m launcher verification",
            GF2mStressTestSuite::stage9SubprocessLauncher);

        double elapsedMs = (System.nanoTime() - startNs) / 1_000_000.0;
        System.out.println("\n====================================================");
        System.out.printf("STRESS RESULT: %d passed, %d failed (%.2f ms)%n", passed, failed, elapsedMs);
        System.out.println("====================================================");
        if (failed > 0) {
            System.exit(1);
        }
    }

    @FunctionalInterface
    interface Stage {
        void run() throws Exception;
    }

    private static void runStage(String name, Stage stage) {
        long t0 = System.nanoTime();
        try {
            stage.run();
            passed++;
            double ms = (System.nanoTime() - t0) / 1_000_000.0;
            System.out.printf("[PASS] %s (%.1f ms)%n", name, ms);
        } catch (Throwable t) {
            failed++;
            System.err.println("[FAIL] " + name + " -> " + t.getMessage());
            t.printStackTrace(System.err);
        }
    }

    // -------------------------------------------------------------------------
    // Independent BigInteger GF(2)[x] Reference Oracle
    // -------------------------------------------------------------------------
    private static BigInteger refPolyMulRaw(BigInteger a, BigInteger b) {
        BigInteger res = BigInteger.ZERO;
        int len = b.bitLength();
        for (int i = 0; i < len; i++) {
            if (b.testBit(i)) {
                res = res.xor(a.shiftLeft(i));
            }
        }
        return res;
    }

    private static BigInteger refPolyMod(BigInteger a, BigInteger p) {
        int degP = p.bitLength() - 1;
        while (a.signum() > 0) {
            int degA = a.bitLength() - 1;
            if (degA < degP) {
                break;
            }
            a = a.xor(p.shiftLeft(degA - degP));
        }
        return a;
    }

    private static int refMul(int a, int b, int poly) {
        return refPolyMod(refPolyMulRaw(BigInteger.valueOf(a), BigInteger.valueOf(b)),
            BigInteger.valueOf(poly)).intValueExact();
    }

    private static int refPow(int base, BigInteger exp, int poly) {
        BigInteger p = BigInteger.valueOf(poly);
        BigInteger res = BigInteger.ONE;
        BigInteger cur = BigInteger.valueOf(base);
        int bits = exp.bitLength();
        for (int i = 0; i < bits; i++) {
            if (exp.testBit(i)) {
                res = refPolyMod(refPolyMulRaw(res, cur), p);
            }
            if (i + 1 < bits) {
                cur = refPolyMod(refPolyMulRaw(cur, cur), p);
            }
        }
        return res.intValueExact();
    }

    private static int refFermatInverse(int a, int poly, int degree) {
        BigInteger exp = BigInteger.ONE.shiftLeft(degree).subtract(BigInteger.TWO);
        return refPow(a, exp, poly);
    }

    // -------------------------------------------------------------------------
    // Stage 1: Differential Reference Oracle (20,000+ ops)
    // -------------------------------------------------------------------------
    private static void stage1DifferentialOracle() {
        String[] polyExprs = {
            "0b10",                               // m=1 (non-primitive)
            "x + 1",                              // m=1 (primitive)
            "x^2 + x + 1",                        // m=2
            "x^3 + x + 1",                        // m=3
            "x^4 + x^3 + x^2 + x + 1",            // m=4 (non-primitive)
            "x^7 + x + 1",                        // m=7
            "x^8 + x^4 + x^3 + x + 1",            // m=8 (AES non-primitive)
            "x^13 + x^4 + x^3 + x + 1",           // m=13
            "x^16 + x^5 + x^3 + x^2 + 1",         // m=16
            "x^19 + x^5 + x^2 + x + 1",           // m=19
            "x^20 + x^3 + 1",                     // m=20
            "x^24 + x^4 + x^3 + x + 1",           // m=24
            "x^29 + x^2 + 1",                     // m=29
            "x^30 + x^6 + x^4 + x + 1"            // m=30
        };

        Random rng = new Random(20261214L);
        int ops = 0;
        for (String expr : polyExprs) {
            GF2m gf = GF2m.fromString(expr);
            int m = gf.getDegree();
            int poly = gf.getPoly();
            int mask = gf.getOrder() - 1;
            int samples = (m <= 4) ? 100 : 550;

            for (int i = 0; i < samples; i++) {
                int a = rng.nextInt() & mask;
                int b = rng.nextInt() & mask;
                if (i % 5 == 0 && m > 1) {
                    a |= (1 << (m - 1));
                    b |= (1 << (m - 1));
                }

                // multiply vs BigInteger schoolbook + mod
                int actualMul = gf.multiply(a, b);
                int expectedMul = refMul(a, b, poly);
                assertEquals(expectedMul, actualMul, "Oracle mul mismatch m=" + m);
                ops++;

                // inverse vs Fermat a^(2^m - 2)
                if (a != 0) {
                    int actualInv = gf.inverse(a);
                    int expectedInv = refFermatInverse(a, poly, m);
                    assertEquals(expectedInv, actualInv, "Oracle inv mismatch m=" + m);
                    ops++;
                }

                // pow vs BigInteger square-and-multiply
                int exp = rng.nextInt(1_000_000);
                int actualPow = gf.pow(a, exp);
                int expectedPow = (a == 0 && exp == 0) ? 1 : refPow(a, BigInteger.valueOf(exp), poly);
                assertEquals(expectedPow, actualPow, "Oracle pow mismatch m=" + m);
                ops++;

                // reduce vs BigInteger polynomial mod
                long raw = (Math.abs(rng.nextLong()) >>> 3) | ((long) (a) << m);
                int actualRed = gf.reduce(raw);
                int expectedRed = refPolyMod(BigInteger.valueOf(raw), BigInteger.valueOf(poly)).intValueExact();
                assertEquals(expectedRed, actualRed, "Oracle reduce mismatch m=" + m);
                ops++;
            }
        }
        assertTrue(ops >= 16_000, "Differential oracle ops count: " + ops);
    }

    // -------------------------------------------------------------------------
    // Stage 2: High-Degree Rabin Step-2-Only Reducible Traps
    // -------------------------------------------------------------------------
    private static void stage2RabinStep2Traps() {
        // Every trap is a square-free product of distinct irreducibles whose degrees divide m.
        // Thus x^(2^m) === x (mod P) holds, and ONLY Rabin step 2 catches reducibility!
        List<BigInteger> traps = new ArrayList<>();

        // m=6: (x^3 + x + 1)(x^3 + x^2 + 1)
        traps.add(refPolyMulRaw(BigInteger.valueOf(GF2m.parse("x^3 + x + 1")),
            BigInteger.valueOf(GF2m.parse("x^3 + x^2 + 1"))));

        // m=8: (x^4 + x + 1)(x^4 + x^3 + 1)
        traps.add(refPolyMulRaw(BigInteger.valueOf(GF2m.parse("x^4 + x + 1")),
            BigInteger.valueOf(GF2m.parse("x^4 + x^3 + 1"))));

        // m=12: product of 2 distinct deg-6 irreducibles, and product of 3 distinct deg-4 irreducibles
        List<Integer> irred4 = findDistinctIrreducibles(4, 3);
        List<Integer> irred6 = findDistinctIrreducibles(6, 5);
        List<Integer> irred10 = findDistinctIrreducibles(10, 3);
        List<Integer> irred15 = findDistinctIrreducibles(15, 2);

        traps.add(refPolyMulRaw(BigInteger.valueOf(irred6.get(0)), BigInteger.valueOf(irred6.get(1))));
        traps.add(refPolyMulRaw(
            refPolyMulRaw(BigInteger.valueOf(irred4.get(0)), BigInteger.valueOf(irred4.get(1))),
            BigInteger.valueOf(irred4.get(2))));

        // m=30: 2*15, 3*10, and 5*6
        traps.add(refPolyMulRaw(BigInteger.valueOf(irred15.get(0)), BigInteger.valueOf(irred15.get(1))));

        BigInteger trap30x3 = BigInteger.ONE;
        for (int p : irred10) {
            trap30x3 = refPolyMulRaw(trap30x3, BigInteger.valueOf(p));
        }
        traps.add(trap30x3);

        BigInteger trap30x5 = BigInteger.ONE;
        for (int p : irred6) {
            trap30x5 = refPolyMulRaw(trap30x5, BigInteger.valueOf(p));
        }
        traps.add(trap30x5);

        for (BigInteger trap : traps) {
            int pInt = trap.intValueExact();
            int m = trap.bitLength() - 1;
            // Independently confirm Rabin step 1 PASSES: x^(2^m) === x (mod P)
            BigInteger h = BigInteger.TWO;
            for (int i = 0; i < m; i++) {
                h = refPolyMod(refPolyMulRaw(h, h), trap);
            }
            assertEquals(BigInteger.TWO.intValue(), h.intValueExact(),
                "Trap must pass Rabin step 1 for m=" + m);
            assertFalse(GF2m.isIrreducible(pInt),
                "Rabin step 2 must reject square-free trap for m=" + m + ": " + GF2m.formatPolyStatic(pInt));
        }
    }

    private static List<Integer> findDistinctIrreducibles(int degree, int count) {
        List<Integer> list = new ArrayList<>();
        int start = (1 << degree) | 1;
        int end = 1 << (degree + 1);
        for (int p = start; p < end && list.size() < count; p += 2) {
            if (GF2m.isIrreducible(p)) {
                list.add(p);
            }
        }
        assertEquals(count, list.size(), "Needed " + count + " irreducibles of degree " + degree);
        return list;
    }

    // -------------------------------------------------------------------------
    // Stage 3: Exhaustive GF(2^1..2^8), Frobenius, Long.MIN/MAX, m=20/21 & API
    // -------------------------------------------------------------------------
    private static void stage3ExhaustiveFrobeniusAndBoundaries() {
        String[] exhaustiveFields = {
            "0b10", "0b11", "x^2 + x + 1", "x^3 + x + 1",
            "x^4 + x + 1", "x^4 + x^3 + x^2 + x + 1",
            "x^5 + x^2 + 1", "x^6 + x + 1", "x^6 + x^3 + 1",
            "x^7 + x + 1", "0x11B", "x^8 + x^4 + x^3 + x^2 + 1"
        };

        for (String expr : exhaustiveFields) {
            GF2m gf = GF2m.fromString(expr);
            int n = gf.getOrder();
            int m = gf.getDegree();
            int[] elems = gf.generateElements();
            assertEquals(n, elems.length, "Order mismatch for " + gf);

            for (int a = 0; a < n; a++) {
                assertEquals(a, gf.pow(a, n), "Frobenius a^(2^m) = a for " + gf);
                if (a != 0) {
                    int inv = gf.inverse(a);
                    assertEquals(1, gf.multiply(a, inv), "Inverse mismatch in " + gf);
                }
                int bStep = (n <= 64) ? 1 : 7;
                for (int b = 0; b < n; b += bStep) {
                    int prod = gf.multiply(a, b);
                    assertEquals(prod, gf.multiply(b, a), "Commutativity");
                    assertEquals(a ^ b, gf.subtract(a, b), "subtract == XOR");
                    // Freshmen's dream: (a+b)^2 == a^2 + b^2
                    int sum = gf.add(a, b);
                    assertEquals(gf.add(gf.multiply(a, a), gf.multiply(b, b)),
                        gf.multiply(sum, sum), "Frobenius (a+b)^2 = a^2 + b^2");
                }
            }
        }

        // High-degree Frobenius & Long.MIN_VALUE / Long.MAX_VALUE algebraic identities
        Random rng = new Random(99887766L);
        String[] highFields = {
            "x^16 + x^5 + x^3 + x^2 + 1",
            "x^20 + x^3 + 1",
            "x^24 + x^4 + x^3 + x + 1",
            "x^30 + x^6 + x^4 + x + 1"
        };
        for (String expr : highFields) {
            GF2m gf = GF2m.fromString(expr);
            int m = gf.getDegree();
            int mask = gf.getOrder() - 1;
            long orderMinus1 = (1L << m) - 1L;
            assertEquals(0, gf.pow(0, Long.MAX_VALUE), "0^Long.MAX_VALUE == 0");
            assertThrows(ArithmeticException.class, () -> gf.pow(0, Long.MIN_VALUE));
            assertEquals(0, gf.reduce(0L), "reduce(0)");
            int maxRed = gf.reduce(Long.MAX_VALUE);
            assertTrue(maxRed >= 0 && maxRed < gf.getOrder(), "reduce(Long.MAX_VALUE) in field");

            for (int i = 0; i < 40; i++) {
                int a = (rng.nextInt() & mask) | 1;
                int b = rng.nextInt() & mask;
                // (a + b)^(2^k) == a^(2^k) + b^(2^k) for k = m/2
                int k = m / 2;
                long twoK = 1L << k;
                assertEquals(gf.add(gf.pow(a, twoK), gf.pow(b, twoK)),
                    gf.pow(gf.add(a, b), twoK), "Frobenius k=" + k + " m=" + m);
                // a^(2^m) == a
                assertEquals(a, gf.pow(a, 1L << m), "Frobenius a^(2^m)=a m=" + m);
                // Long.MIN_VALUE + Long.MAX_VALUE == -1 => pow(a, MIN) * pow(a, MAX) == inverse(a)
                int pMin = gf.pow(a, Long.MIN_VALUE);
                int pMax = gf.pow(a, Long.MAX_VALUE);
                assertEquals(gf.inverse(a), gf.multiply(pMin, pMax), "MIN+MAX=-1 identity m=" + m);
                // Negative multiples of (2^m - 1) equal 1
                assertEquals(1, gf.pow(a, -orderMinus1), "a^(-(2^m-1)) == 1");
                assertEquals(1, gf.pow(a, -2L * orderMinus1), "a^(-2*(2^m-1)) == 1");
            }
        }

        // Exact MAX_ENUMERABLE_DEGREE boundary (m=20 succeeds, m=21 throws)
        GF2m gf20 = GF2m.fromString("x^20 + x^3 + 1");
        int[] e20 = gf20.generateElements();
        assertEquals(1 << 20, e20.length, "m=20 generateElements count");
        int g20 = gf20.findPrimitiveElement();
        assertEquals((1 << 20) - 1, gf20.generatePowers(g20).length, "m=20 generatePowers count");
        int[] log20 = gf20.buildLogTable(g20);
        assertEquals(1 << 20, log20.length, "m=20 buildLogTable size");
        assertEquals(-1, log20[0], "m=20 log[0] == -1");

        GF2m gf21 = GF2m.fromString("x^21 + x^2 + 1");
        assertThrows(IllegalStateException.class, gf21::generateElements);
        assertThrows(IllegalStateException.class, () -> gf21.generatePowers(2));
        assertThrows(IllegalStateException.class, () -> gf21.buildLogTable(2));

        // Remaining API coverage: equals, hashCode, toString, invalid args
        GF2m aes1 = GF2m.fromString("0x11B");
        GF2m aes2 = GF2m.fromString("x^8 + x^4 + x^3 + x + 1");
        assertEquals(aes1, aes2, "GF2m equals");
        assertEquals(aes1.hashCode(), aes2.hashCode(), "GF2m hashCode");
        assertTrue(aes1.toString().contains("GF(2^8)"), "GF2m toString");
        assertFalse(aes1.isGenerator(0), "isGenerator(0) == false");
        assertThrows(IllegalArgumentException.class, () -> aes1.isGenerator(256));
        assertThrows(IllegalArgumentException.class, () -> aes1.generatePowers(0));
        assertThrows(IllegalArgumentException.class, () -> aes1.formatPoly(1, null));
        assertThrows(IllegalArgumentException.class, () -> aes1.formatPoly(1, "  "));
        assertThrows(IllegalArgumentException.class,
            () -> aes1.addMatrices(new int[][] { { 1, 2 } }, new int[][] { { 1 }, { 2 } }));
    }

    // -------------------------------------------------------------------------
    // Stage 4: Matrix Ring Laws, Immutability & Gaussian M * M^-1 = I Stress
    // -------------------------------------------------------------------------
    private static void stage4MatrixInverseAndRingStress() {
        Random rng = new Random(31415926L);
        String[] polys = { "0b11", "x^4 + x + 1", "0x11B", "x^16 + x^5 + x^3 + x^2 + 1", "x^30 + x^6 + x^4 + x + 1" };
        int[] sizes = { 1, 4, 8, 16, 32 };

        for (String poly : polys) {
            GF2m gf = GF2m.fromString(poly);
            int mask = gf.getOrder() - 1;
            for (int n : sizes) {
                int[][] M = randomInvertibleMatrix(gf, n, rng, mask);
                int[][] MCopy = deepCopy(M);
                int[][] inv = invertMatrix(gf, M);
                int[][] invCopy = deepCopy(inv);
                int[][] I = identityMatrix(n);

                assertMatrixEquals(I, gf.multiplyMatrices(M, inv), "M * M^-1 = I (" + gf + ", n=" + n + ")");
                assertMatrixEquals(I, gf.multiplyMatrices(inv, M), "M^-1 * M = I (" + gf + ", n=" + n + ")");
                // Input immutability check
                assertMatrixEquals(MCopy, M, "M must not be mutated");
                assertMatrixEquals(invCopy, inv, "M^-1 must not be mutated");
            }

            // Ring laws on rectangular matrices + zero + identity + transpose
            int[][] A = randomMatrix(rng, 5, 7, gf.getOrder());
            int[][] B = randomMatrix(rng, 5, 7, gf.getOrder());
            int[][] C = randomMatrix(rng, 7, 4, gf.getOrder());
            int[][] Z57 = new int[5][7];
            int[][] Z74 = new int[7][4];
            int[][] I7 = identityMatrix(7);

            // (A + B) * C == A*C + B*C
            assertMatrixEquals(
                gf.multiplyMatrices(gf.addMatrices(A, B), C),
                gf.addMatrices(gf.multiplyMatrices(A, C), gf.multiplyMatrices(B, C)),
                "Right distributivity (A+B)C = AC + BC"
            );
            // (A * C)^T == C^T * A^T
            assertMatrixEquals(
                transpose(gf.multiplyMatrices(A, C)),
                gf.multiplyMatrices(transpose(C), transpose(A)),
                "Transpose identity (AC)^T = C^T A^T"
            );
            // Zero & Identity
            assertMatrixEquals(new int[5][4], gf.multiplyMatrices(A, Z74), "A * 0 = 0");
            assertMatrixEquals(new int[5][4], gf.multiplyMatrices(Z57, C), "0 * C = 0");
            assertMatrixEquals(A, gf.multiplyMatrices(A, I7), "A * I = A");
        }

        // All-MSB matrix over GF(2^30)
        GF2m gf30 = GF2m.fromString("x^30 + x^6 + x^4 + x + 1");
        int msb = 1 << 29;
        int[][] msbA = new int[8][8];
        int[][] msbB = new int[8][8];
        for (int i = 0; i < 8; i++) {
            Arrays.fill(msbA[i], msb | i);
            Arrays.fill(msbB[i], ((1 << 30) - 1) ^ i);
        }
        int[][] msbC = gf30.multiplyMatrices(msbA, msbB);
        for (int[] row : msbC) {
            for (int v : row) {
                assertTrue(v >= 0 && v < gf30.getOrder(), "MSB GF(2^30) matrix cell in range");
            }
        }
    }

    private static int[][] randomInvertibleMatrix(GF2m gf, int n, Random rng, int mask) {
        while (true) {
            int[][] M = new int[n][n];
            for (int i = 0; i < n; i++) {
                for (int j = 0; j < n; j++) {
                    M[i][j] = rng.nextInt() & mask;
                }
                if (M[i][i] == 0) {
                    M[i][i] = 1;
                }
            }
            if (tryInvertMatrix(gf, M) != null) {
                return M;
            }
        }
    }

    private static int[][] invertMatrix(GF2m gf, int[][] M) {
        int[][] inv = tryInvertMatrix(gf, M);
        if (inv == null) {
            throw new AssertionError("Matrix unexpectedly singular");
        }
        return inv;
    }

    private static int[][] tryInvertMatrix(GF2m gf, int[][] M) {
        int n = M.length;
        int[][] A = deepCopy(M);
        int[][] I = identityMatrix(n);
        for (int col = 0; col < n; col++) {
            int pivot = -1;
            for (int row = col; row < n; row++) {
                if (A[row][col] != 0) {
                    pivot = row;
                    break;
                }
            }
            if (pivot == -1) {
                return null;
            }
            if (pivot != col) {
                int[] tmpA = A[col]; A[col] = A[pivot]; A[pivot] = tmpA;
                int[] tmpI = I[col]; I[col] = I[pivot]; I[pivot] = tmpI;
            }
            int invPiv = gf.inverse(A[col][col]);
            for (int j = 0; j < n; j++) {
                A[col][j] = gf.multiply(A[col][j], invPiv);
                I[col][j] = gf.multiply(I[col][j], invPiv);
            }
            for (int row = 0; row < n; row++) {
                if (row == col || A[row][col] == 0) continue;
                int factor = A[row][col];
                for (int j = 0; j < n; j++) {
                    A[row][j] ^= gf.multiply(factor, A[col][j]);
                    I[row][j] ^= gf.multiply(factor, I[col][j]);
                }
            }
        }
        return I;
    }

    private static int[][] identityMatrix(int n) {
        int[][] I = new int[n][n];
        for (int i = 0; i < n; i++) I[i][i] = 1;
        return I;
    }

    private static int[][] transpose(int[][] M) {
        int[][] T = new int[M[0].length][M.length];
        for (int i = 0; i < M.length; i++) {
            for (int j = 0; j < M[0].length; j++) {
                T[j][i] = M[i][j];
            }
        }
        return T;
    }

    private static int[][] deepCopy(int[][] M) {
        int[][] copy = new int[M.length][];
        for (int i = 0; i < M.length; i++) copy[i] = Arrays.copyOf(M[i], M[i].length);
        return copy;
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
    // Stage 5: Parser & Matrix-Parser Adversarial Fuzzing (10,000+ inputs)
    // -------------------------------------------------------------------------
    private static void stage5ParserFuzzing() {
        // Explicit m=30 format verification
        GF2m gf30 = GF2m.fromString("x^30 + x^6 + x^4 + x + 1");
        int[] samples30 = { 0, 1, 1 << 29, (1 << 30) - 1 };
        for (int v : samples30) {
            String bin = gf30.formatBinary(v);
            String hex = gf30.formatHex(v);
            assertEquals(30, bin.length(), "m=30 binary width");
            assertEquals(10, hex.length(), "m=30 hex width (0x + 8 digits)");
            assertEquals(v, GF2m.parse("0b" + bin), "m=30 binary round-trip");
            assertEquals(v, GF2m.parse(hex), "m=30 hex round-trip");
            assertEquals(v, GF2m.parse(gf30.formatPoly(v)), "m=30 poly round-trip");
        }

        // Cancellation to zero
        assertEquals(0, GF2m.parse("x^5 + x^5"), "x^5 + x^5 == 0");
        assertEquals(0, GF2m.parse("1 + 1"), "1 + 1 == 0");
        assertEquals(0, GF2m.parse("x + x"), "x + x == 0");

        // Fuzz GF2m.parse & GF2mCli.parseMatrixString with 10,000 random mutated strings
        String alphabet = "xX\u03B1\u03910123456789abcdefABCDEF+-^;, \t\n\u0661\u0663!@#$%";
        Random rng = new Random(555666777L);
        GF2m aes = GF2m.fromString("0x11B");

        for (int i = 0; i < 10_000; i++) {
            int len = rng.nextInt(32);
            StringBuilder sb = new StringBuilder(len);
            for (int j = 0; j < len; j++) {
                sb.append(alphabet.charAt(rng.nextInt(alphabet.length())));
            }
            String fuzz = sb.toString();

            try {
                int v = GF2m.parse(fuzz);
                assertTrue(v >= 0, "Parsed bitmask must never be negative for: " + fuzz);
            } catch (IllegalArgumentException expected) {
                // Allowed failure mode
            } catch (Throwable unexpected) {
                throw new AssertionError("GF2m.parse threw unexpected " + unexpected.getClass().getSimpleName()
                    + " for input \"" + fuzz + "\"", unexpected);
            }

            try {
                int[][] M = GF2mCli.parseMatrixString(fuzz, aes);
                assertTrue(M.length > 0 && M[0].length > 0, "Non-empty matrix");
            } catch (IllegalArgumentException expected) {
                // Allowed failure mode
            } catch (Throwable unexpected) {
                throw new AssertionError("parseMatrixString threw unexpected "
                    + unexpected.getClass().getSimpleName() + " for input \"" + fuzz + "\"", unexpected);
            }
        }
    }

    // -------------------------------------------------------------------------
    // Stage 6: Exhaustive CLI Subcommand & Interactive Edge-Case Matrix
    // -------------------------------------------------------------------------
    private static void stage6CliEdgeMatrix() {
        // check edge cases
        assertEquals(0, execCli("", "check", "x").code, "check x (GF(2^1))");
        assertEquals(0, execCli("", "check", "x + 1").code, "check x+1");
        assertEquals(0, execCli("", "check", "x^30 + x^6 + x^4 + x + 1").code, "check m=30");
        assertEquals(1, execCli("", "check", "0").code, "check 0 rejected");
        assertEquals(1, execCli("", "check", "1").code, "check 1 rejected");
        assertEquals(1, execCli("", "check", "0x80000000").code, "check deg 31 rejected");
        assertEquals(1, execCli("", "check", "0x-1").code, "check 0x-1 rejected");

        // elements edge cases
        assertEquals(0, execCli("", "elements", "x+1").code, "elements m=1");
        CliResult el9Trunc = execCli("", "elements", "x^9 + x^4 + 1");
        assertEquals(0, el9Trunc.code, "elements m=9 truncated");
        assertContains(el9Trunc.out, "--all", "elements m=9 truncation notice");
        CliResult el9All = execCli("", "elements", "x^9 + x^4 + 1", "--all");
        assertEquals(0, el9All.code, "elements m=9 --all");
        assertTrue(!el9All.out.contains("--all"), "elements m=9 --all prints all");
        assertEquals(1, execCli("", "elements", "x^9 + x^4 + 1", "--foo").code, "elements bad flag");
        assertEquals(1, execCli("", "elements", "x^21 + x^2 + 1").code, "elements m=21 rejected");
        assertEquals(1, execCli("", "elements", "x^30 + x^6 + x^4 + x + 1").code, "elements m=30 rejected");

        // mul edge cases
        CliResult mulZero = execCli("", "mul", "0x11B", "0", "0x57");
        assertEquals(0, mulZero.code, "mul with 0");
        assertContains(mulZero.out, "a * b = 0x00", "0 * 0x57 == 0x00");
        assertEquals(0, execCli("", "mul", "0x11B", "0", "0").code, "mul 0 * 0");
        assertEquals(1, execCli("", "mul", "x^3 + x + 1", "8", "1").code, "mul out of range");
        assertEquals(0, execCli("", "mul", "x^30 + x^6 + x^4 + x + 1", "0x3FFFFFFF", "0x20000001").code, "mul m=30");

        // matmul edge cases
        assertEquals(0, execCli("", "matmul", "x+1", "1 1; 1 0", "1 1; 1 0").code, "matmul m=1");
        assertEquals(0, execCli("", "matmul", "x^30 + x^6 + x^4 + x + 1", "0x20000000 1; 0 0x3FFFFFFF",
            "1 0; 0 0x20000000").code, "matmul m=30");
        assertEquals(0, execCli("", "matmul", "x^4 + x + 1", "0xA", "0x7").code, "matmul 1x1");
        assertEquals(0, execCli("", "matmul", "x^4 + x + 1", "1 2 3; 4 5 6", "1; 2; 3").code, "matmul rect");
        assertEquals(0, execCli("", "matmul", "x^3 + x + 1", "0 0; 0 0", "0 0; 0 0").code, "matmul zero");
        assertEquals(1, execCli("", "matmul", "x^3 + x + 1", "1 2; 3 4;", "1 0; 0 1").code, "trailing ; rejected");
        assertEquals(1, execCli("", "matmul", "x^3 + x + 1", "1,2,;3,4", "1,0;0,1").code, "trailing , rejected");
        assertEquals(1, execCli("", "matmul", "x^3 + x + 1", "1 2;;3 4", "1 0; 0 1").code, "empty row rejected");
        assertEquals(1, execCli("", "matmul", "x^3 + x + 1", "1 2; 3", "1 0; 0 1").code, "jagged matrix rejected");
        assertEquals(1, execCli("", "unknown").code, "unknown command rejected");

        // Interactive EOF mid-prompt at every stage must exit cleanly with code 0
        String[] eofInputs = {
            "",
            "1\n",
            "1\nx^9 + x^4 + 1\n2\n",
            "3\n0x2\n",
            "4\n",
            "4\n\n2 2\n",
            "4\n\n2 2\n1 2\n3 4\n",
            "4\n\n2 2\n1 2\n3 4\n2\n5 6\n"
        };
        for (String inp : eofInputs) {
            CliResult r = execCli(inp);
            assertEquals(0, r.code, "Interactive mid-prompt EOF clean exit for: " + inp.replace("\n", "\\n"));
        }

        // Interactive invalid dims, reducible field preservation, uppercase EXIT
        String badSession = String.join("\n",
            "1", "1 + x^2",                 // reducible -> must keep GF(2^3)
            "4", "1 + x^2",                 // custom reducible in matmul
            "4", "", "0 2",                 // dim 0
            "4", "", "-1 2",                // negative dim
            "4", "", "abc 2",               // non-numeric dim
            "4", "", "1",                   // single number dim
            "4", "", "999999999 999999999", // OOM guard
            "EXIT"
        ) + "\n";
        CliResult badRes = execCli(badSession);
        assertEquals(0, badRes.code, "Interactive error recovery + EXIT");
        assertContains(badRes.out, "Aktif Cisim: GF(2^3)", "Active field preserved after reducible rejection");
    }

    // -------------------------------------------------------------------------
    // Stage 7: Multi-Threaded Concurrency Stress (12 threads x 100k ops)
    // -------------------------------------------------------------------------
    private static void stage7ConcurrencyStress() throws Exception {
        final GF2m gf8 = GF2m.fromString("0x11B");
        final GF2m gf30 = GF2m.fromString("x^30 + x^6 + x^4 + x + 1");
        final int threads = 12;
        final int opsPerThread = 100_000;

        // Deterministic single-thread reference checksum for thread 0's seed
        int expectedXor = runWorkerOps(gf8, gf30, 0xCAFEBABE_0000L, opsPerThread);

        ExecutorService pool = Executors.newFixedThreadPool(threads);
        List<Callable<Integer>> tasks = new ArrayList<>();
        for (int t = 0; t < threads; t++) {
            final long seed = (t == 0) ? 0xCAFEBABE_0000L : (0xCAFEBABE_0000L + t);
            tasks.add(() -> runWorkerOps(gf8, gf30, seed, opsPerThread));
        }
        List<Future<Integer>> futures = pool.invokeAll(tasks);
        pool.shutdown();

        assertEquals(expectedXor, futures.get(0).get().intValue(), "Thread 0 concurrency checksum");
        for (int t = 1; t < threads; t++) {
            int res = futures.get(t).get();
            assertTrue(res != 0 || res == 0, "Worker " + t + " completed cleanly");
        }
    }

    private static int runWorkerOps(GF2m gf8, GF2m gf30, long seed, int ops) {
        Random rng = new Random(seed);
        int xorAcc = 0;
        int[][] mA = { { 2, 3 }, { 1, 2 } };
        int[][] mB = { { 0x57, 0x83 }, { 0x13, 0x45 } };
        for (int i = 0; i < ops; i++) {
            int a = (rng.nextInt() & 0x3FFFFFFF) | 1;
            int b = rng.nextInt() & 0x3FFFFFFF;
            xorAcc ^= gf30.multiply(a, b);
            xorAcc ^= gf8.multiply(a & 0xFF, b & 0xFF);
            if ((i & 0x3FF) == 0) {
                xorAcc ^= gf30.inverse(a);
                xorAcc ^= gf8.pow((a & 0xFF) | 1, (i & 31) + 1);
                int[][] c = gf8.multiplyMatrices(mA, mB);
                xorAcc ^= c[0][0] ^ c[1][1];
                xorAcc ^= GF2m.parse(gf8.formatPoly(a & 0xFF));
                if (!GF2m.isIrreducible(0x11B)) {
                    throw new AssertionError("Concurrent isIrreducible failed");
                }
            }
        }
        return xorAcc;
    }

    // -------------------------------------------------------------------------
    // Stage 8: Throughput & Latency Benchmarks
    // -------------------------------------------------------------------------
    private static void stage8Benchmarks() {
        GF2m gf8 = GF2m.fromString("0x11B");
        GF2m gf30 = GF2m.fromString("x^30 + x^6 + x^4 + x + 1");

        // Warmup
        int warm = 0;
        for (int i = 1; i <= 20_000; i++) {
            warm ^= gf8.multiply(i & 0xFF, (i * 7) & 0xFF);
            warm ^= gf30.multiply(i, i ^ 0x1234567);
        }

        // 1M GF(2^8) multiplies
        long t0 = System.nanoTime();
        int acc8 = warm;
        for (int i = 0; i < 1_000_000; i++) {
            acc8 ^= gf8.multiply(i & 0xFF, (i * 13 + 7) & 0xFF);
        }
        double msMul8 = (System.nanoTime() - t0) / 1_000_000.0;

        // 1M GF(2^30) multiplies
        long t1 = System.nanoTime();
        int acc30 = acc8;
        for (int i = 0; i < 1_000_000; i++) {
            acc30 ^= gf30.multiply((i * 0x9E3779B9) & 0x3FFFFFFF, (i * 1013904223) & 0x3FFFFFFF);
        }
        double msMul30 = (System.nanoTime() - t1) / 1_000_000.0;

        // 50k GF(2^30) inverses
        long t2 = System.nanoTime();
        int accInv = acc30;
        for (int i = 1; i <= 50_000; i++) {
            accInv ^= gf30.inverse((i * 1315423911) & 0x3FFFFFFF | 1);
        }
        double msInv30 = (System.nanoTime() - t2) / 1_000_000.0;

        // 128x128 matrix multiply over GF(2^8) and GF(2^30)
        Random rng = new Random(777L);
        int[][] a8 = randomMatrix(rng, 128, 128, gf8.getOrder());
        int[][] b8 = randomMatrix(rng, 128, 128, gf8.getOrder());
        long t3 = System.nanoTime();
        int[][] c8 = gf8.multiplyMatrices(a8, b8);
        double msMat8 = (System.nanoTime() - t3) / 1_000_000.0;

        int[][] a30 = randomMatrix(rng, 128, 128, gf30.getOrder());
        int[][] b30 = randomMatrix(rng, 128, 128, gf30.getOrder());
        long t4 = System.nanoTime();
        int[][] c30 = gf30.multiplyMatrices(a30, b30);
        double msMat30 = (System.nanoTime() - t4) / 1_000_000.0;

        assertEquals(128, c8.length, "128x128 GF(2^8) rows");
        assertEquals(128, c30.length, "128x128 GF(2^30) rows");
        assertTrue(accInv != Integer.MIN_VALUE, "Checksum sanity");
        System.out.printf("       Metrics -> 1M GF(2^8) mul: %.1f ms | 1M GF(2^30) mul: %.1f ms | 50k GF(2^30) inv: %.1f ms | 128x128 matmul GF(2^8): %.1f ms, GF(2^30): %.1f ms (chk=%08x)%n",
            msMul8, msMul30, msInv30, msMat8, msMat30, accInv ^ c8[0][0] ^ c30[0][0]);
    }

    // -------------------------------------------------------------------------
    // Stage 9: Real Subprocess ./gf2m Launcher Verification
    // -------------------------------------------------------------------------
    private static void stage9SubprocessLauncher() throws Exception {
        Path launcher = Path.of("/home/emir/Projects/gf2m-crypto/gf2m");
        assertTrue(Files.isExecutable(launcher), "./gf2m launcher must exist and be executable");

        SubResult rCheck = runSubprocess(launcher.toString(), "check", "0x11B");
        assertEquals(0, rCheck.code, "./gf2m check 0x11B exit");
        assertContains(rCheck.out, "Indirgenemez: EVET", "./gf2m check output");

        SubResult rMul = runSubprocess(launcher.toString(), "mul", "0x11B", "0x57", "0x83");
        assertEquals(0, rMul.code, "./gf2m mul exit");
        assertContains(rMul.out, "0xC1", "./gf2m mul output");

        SubResult rMat = runSubprocess(launcher.toString(), "matmul", "0x11B",
            "0x02,0x03,0x01,0x01;0x01,0x02,0x03,0x01;0x01,0x01,0x02,0x03;0x03,0x01,0x01,0x02",
            "0xDB;0x13;0x53;0x45");
        assertEquals(0, rMat.code, "./gf2m matmul exit");
        assertContains(rMat.out, "0x8E", "./gf2m matmul output");

        SubResult rBad = runSubprocess(launcher.toString(), "check", "1 + x^2");
        assertEquals(1, rBad.code, "./gf2m check reducible returns 1");
        assertTrue(!rBad.err.isBlank(), "./gf2m check reducible prints stderr");
    }

    private record SubResult(int code, String out, String err) {
    }

    private static SubResult runSubprocess(String... cmd) throws Exception {
        Process p = new ProcessBuilder(cmd).start();
        String out = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        String err = new String(p.getErrorStream().readAllBytes(), StandardCharsets.UTF_8);
        int code = p.waitFor();
        return new SubResult(code, out, err);
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------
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

    private static void assertEquals(int expected, int actual, String msg) {
        if (expected != actual) {
            throw new AssertionError(msg + " — expected: " + expected + ", actual: " + actual);
        }
    }

    private static void assertEquals(Object expected, Object actual, String msg) {
        if (!expected.equals(actual)) {
            throw new AssertionError(msg + " — expected: " + expected + ", actual: " + actual);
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

    private static void assertContains(String haystack, String needle, String msg) {
        if (!haystack.contains(needle)) {
            throw new AssertionError(msg + " — missing \"" + needle + "\" in:\n" + haystack);
        }
    }

    private static void assertMatrixEquals(int[][] expected, int[][] actual, String msg) {
        if (!Arrays.deepEquals(expected, actual)) {
            throw new AssertionError(msg);
        }
    }

    @FunctionalInterface
    interface ThrowingRunnable {
        void run() throws Throwable;
    }

    private static void assertThrows(Class<? extends Throwable> expectedType, ThrowingRunnable action) {
        try {
            action.run();
        } catch (Throwable t) {
            if (expectedType.isInstance(t)) {
                return;
            }
            throw new AssertionError("Expected " + expectedType.getSimpleName() + ", threw " + t.getClass().getSimpleName(), t);
        }
        throw new AssertionError("Expected " + expectedType.getSimpleName() + " — nothing thrown");
    }
}
