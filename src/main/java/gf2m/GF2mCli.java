package gf2m;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Interactive and subcommand CLI for GF(2^m) field generation, element
 * multiplication, and matrix multiplication.
 */
public final class GF2mCli {

    private static final String DEFAULT_POLY = "x^3 + x + 1";
    static final int MAX_INTERACTIVE_DIM = 256;
    static final int MAX_MATRIX_INPUT_CHARS = 262_144;

    private GF2mCli() {
    }

    public static void main(String[] args) {
        System.exit(run(args, System.in, System.out, System.err));
    }

    /**
     * Testable CLI entrypoint returning 0 on success or 1 on invalid input/error.
     */
    public static int run(String[] args, InputStream in, PrintStream out, PrintStream err) {
        if (args == null || args.length == 0) {
            return runInteractive(in, out, err);
        }
        if (args[0] == null) {
            err.println("Hata: Komut null olamaz. Yardim icin --help kullanin.");
            return 1;
        }

        String cmd = args[0].trim().toLowerCase(Locale.ROOT);
        try {
            switch (cmd) {
                case "-h", "--help", "help" -> {
                    requireArgs(args, 1, "Kullanim: --help");
                    printHelp(out);
                    return 0;
                }
                case "check" -> {
                    requireArgs(args, 2, "Kullanim: check <polinom>");
                    return cmdCheck(args[1], out, err);
                }
                case "elements" -> {
                    if (args.length < 2 || args.length > 3) {
                        throw new IllegalArgumentException("Kullanim: elements <polinom> [--all]");
                    }
                    boolean showAll = args.length == 3 && "--all".equals(args[2]);
                    if (args.length == 3 && !showAll) {
                        throw new IllegalArgumentException("Bilinmeyen secenek: " + args[2] + " (--all bekleniyordu)");
                    }
                    return cmdElements(GF2m.fromString(args[1]), showAll, out);
                }
                case "mul" -> {
                    requireArgs(args, 4, "Kullanim: mul <polinom> <a> <b>");
                    return cmdMul(GF2m.fromString(args[1]), args[2], args[3], out);
                }
                case "matmul" -> {
                    requireArgs(args, 4, "Kullanim: matmul <polinom> <matrisA> <matrisB>");
                    return cmdMatMul(args[1], args[2], args[3], out);
                }
                case "demo" -> {
                    requireArgs(args, 1, "Kullanim: demo");
                    cmdDemo(out);
                    return 0;
                }
                default -> {
                    err.println("Hata: Bilinmeyen komut '" + args[0] + "'. Yardim icin --help kullanin.");
                    return 1;
                }
            }
        } catch (IllegalArgumentException | IllegalStateException | ArithmeticException e) {
            err.println("Hata: " + e.getMessage());
            return 1;
        }
    }

    private static void requireArgs(String[] args, int expected, String usage) {
        if (args.length != expected) {
            throw new IllegalArgumentException(usage);
        }
        for (int i = 0; i < expected; i++) {
            if (args[i] == null) {
                throw new IllegalArgumentException("Arguman " + i + " null olamaz");
            }
        }
    }

    private static void printHelp(PrintStream out) {
        out.println("""
            GF(2^m) Kriptoloji CLI Araci
            Kullanim:
              ./gf2m                              Etkilesimli menu modu
              ./gf2m check <polinom>              Polinom indirgenemezlik ve uretec kontrolu
              ./gf2m elements <p> [--all]         GF(2^m) elemanlarini uret (Ister 1)
              ./gf2m mul <p> <a> <b>              Iki elemanin carpimi (Ister 2)
              ./gf2m matmul <p> <A> <B>           Iki matrisin carpimi (Ister 3)
              ./gf2m demo                         BLM 323 & AES hazir ornekleri
              ./gf2m --help                       Bu yardim mesaji

            Alternatif (dogrudan Java ile):
              java -cp out gf2m.GF2mCli [komut ...]

            Girdi Formatlari:
              Polinom/Eleman: "x^3 + x + 1", "0x11B", "0b100011011", "283"
              Matris (CLI):   Satirlar ';', hucreler ',' veya bosluk ile ayrilir.
                              Ornek: "0x02,0x03;0x01,0x02" veya "1 2; 3 4"
            """);
    }

    private static int cmdCheck(String polyExpr, PrintStream out, PrintStream err) {
        int poly = GF2m.parse(polyExpr);
        if (!GF2m.isIrreducible(poly)) {
            err.println("Hata: Polinom GF(2) uzerinde indirgenemez degil (veya derece [1, "
                + GF2m.MAX_DEGREE + "] disinda): " + GF2m.formatPolyStatic(poly));
            return 1;
        }
        GF2m gf = new GF2m(poly);
        int gen = gf.findPrimitiveElement();
        out.println("Cisim       : " + gf);
        out.println("Derece (m)  : " + gf.getDegree() + " | Eleman Sayisi (2^m): " + gf.getOrder());
        out.println("Hex / Bin   : 0x" + Integer.toHexString(poly).toUpperCase(Locale.ROOT)
            + " / 0b" + Integer.toBinaryString(poly));
        out.println("Indirgenemez: EVET");
        out.println("Ilkel (x)   : " + (gf.isPrimitive() ? "EVET" : "HAYIR"));
        out.println("En kucuk uretec g: " + gf.formatPoly(gen) + " (" + gf.formatHex(gen) + ")");
        return 0;
    }

    private static int cmdElements(GF2m gf, boolean showAll, PrintStream out) {
        int[] elements = gf.generateElements();
        int gen = gf.findPrimitiveElement();
        int[] log = gf.buildLogTable(gen);

        out.println("Cisim: " + gf + " | Eleman: " + elements.length
            + " | Primitive: " + gf.isPrimitive()
            + " | Uretec g = " + gf.formatPoly(gen) + " (" + gf.formatHex(gen) + ")");

        int m = gf.getDegree();
        int order = gf.getOrder();
        boolean truncated = m > 8 && !showAll;

        int idxW = 3;
        int binW = Math.max(6, m);
        int hexW = 5;
        int polyW = 11;
        int powW = 6;
        if (truncated) {
            for (int i = 0; i < 32; i++) {
                int e = elements[i];
                idxW = Math.max(idxW, Integer.toString(e).length());
                hexW = Math.max(hexW, gf.formatHex(e).length());
                polyW = Math.max(polyW, gf.formatPoly(e).length());
                if (e != 0) {
                    powW = Math.max(powW, 2 + Integer.toString(log[e]).length());
                }
            }
            for (int i = elements.length - 16; i < elements.length; i++) {
                int e = elements[i];
                idxW = Math.max(idxW, Integer.toString(e).length());
                hexW = Math.max(hexW, gf.formatHex(e).length());
                polyW = Math.max(polyW, gf.formatPoly(e).length());
                if (e != 0) {
                    powW = Math.max(powW, 2 + Integer.toString(log[e]).length());
                }
            }
        } else {
            int maxElem = order - 1;
            idxW = Math.max(idxW, Integer.toString(maxElem).length());
            hexW = Math.max(hexW, gf.formatHex(maxElem).length());
            polyW = Math.max(polyW, gf.formatPoly(maxElem).length());
            powW = Math.max(powW, 2 + Integer.toString(Math.max(0, order - 2)).length());
        }

        String fmt = "%-" + idxW + "s  %-" + binW + "s  %-" + hexW + "s  %-" + polyW + "s  %-" + powW + "s%n";
        out.printf(fmt, "#", "Binary", "Hex", "Polinom (x)", "Kuvvet");
        out.println("-".repeat(idxW + binW + hexW + polyW + powW + 8));

        if (truncated) {
            for (int i = 0; i < 32; i++) {
                printElementRow(gf, elements[i], log, fmt, out);
            }
            out.println("... (" + (elements.length - 48) + " eleman atlandi; tumunu gormek icin --all kullanin) ...");
            for (int i = elements.length - 16; i < elements.length; i++) {
                printElementRow(gf, elements[i], log, fmt, out);
            }
        } else {
            for (int e : elements) {
                printElementRow(gf, e, log, fmt, out);
            }
        }
        return 0;
    }

    private static void printElementRow(GF2m gf, int e, int[] log, String fmt, PrintStream out) {
        String powStr = (e == 0) ? "-" : ("g^" + log[e]);
        out.printf(fmt, e, gf.formatBinary(e), gf.formatHex(e), gf.formatPoly(e), powStr);
    }

    private static int cmdMul(GF2m gf, String aExpr, String bExpr, PrintStream out) {
        int a = GF2m.parse(aExpr);
        int b = GF2m.parse(bExpr);
        int prod = gf.multiply(a, b);

        out.println("Cisim: " + gf);
        printElementDetail(gf, "a    ", a, out);
        printElementDetail(gf, "b    ", b, out);
        printElementDetail(gf, "a * b", prod, out);

        if (gf.getDegree() <= 16 && a != 0 && b != 0) {
            int gen = gf.findPrimitiveElement();
            int[] log = gf.buildLogTable(gen);
            int mod = gf.getOrder() - 1;
            int expSum = (log[a] + log[b]) % mod;
            out.printf("Kuvvet (g = %s): g^%d * g^%d = g^%d (mod %d) = %s%n",
                gf.formatPoly(gen), log[a], log[b], expSum, mod, gf.formatHex(prod));
        }

        if (a != 0) {
            int invA = gf.inverse(a);
            out.println("a^-1 : " + gf.formatHex(invA) + " (" + gf.formatPoly(invA) + ")");
        }
        if (b != 0) {
            int invB = gf.inverse(b);
            out.println("b^-1 : " + gf.formatHex(invB) + " (" + gf.formatPoly(invB) + ")");
        }
        return 0;
    }

    private static void printElementDetail(GF2m gf, String label, int val, PrintStream out) {
        out.printf("%s = %s | bin=%s | dec=%d | poly=%s%n",
            label, gf.formatHex(val), gf.formatBinary(val), val, gf.formatPoly(val));
    }

    private static int cmdMatMul(String polyExpr, String rawA, String rawB, PrintStream out) {
        GF2m gf = GF2m.fromString(polyExpr);
        int[][] A = parseMatrixString(rawA, gf);
        int[][] B = parseMatrixString(rawB, gf);
        int[][] C = gf.multiplyMatrices(A, B);

        out.println("Cisim: " + gf);
        printMatrix(gf, "Matris A (" + A.length + "x" + A[0].length + ")", A, out);
        printMatrix(gf, "Matris B (" + B.length + "x" + B[0].length + ")", B, out);
        printMatrix(gf, "Sonuc C = A * B (" + C.length + "x" + C[0].length + ")", C, out);
        return 0;
    }

    /**
     * Parses a matrix encoded as "row1; row2; ...". Within each row, cells are split by ','
     * if present (allowing spaces inside polynomial expressions like "x^2 + 1, x"), or by whitespace.
     * Single-column rows encoded as polynomial sums (e.g. "x^2 + 1; x + 1") are supported cleanly.
     */
    static int[][] parseMatrixString(String raw, GF2m gf) {
        if (raw == null || raw.isBlank()) {
            throw new IllegalArgumentException("Matris ifadesi bos olamaz");
        }
        if (raw.length() > MAX_MATRIX_INPUT_CHARS) {
            throw new IllegalArgumentException("Matris ifadesi maksimum uzunlugu asiyor (" + MAX_MATRIX_INPUT_CHARS + " karakter)");
        }
        String[] rawRows = raw.split(";", -1);
        if (rawRows.length > MAX_INTERACTIVE_DIM) {
            throw new IllegalArgumentException("Matris satir sayisi siniri asildi (en fazla " + MAX_INTERACTIVE_DIM + ")");
        }
        List<int[]> rows = new ArrayList<>();
        int expectedCols = -1;
        for (int i = 0; i < rawRows.length; i++) {
            String rowText = rawRows[i].trim();
            if (rowText.isEmpty()) {
                throw new IllegalArgumentException("Matrisin " + (i + 1) + ". satiri bos");
            }
            int[] row = parseMatrixRow(rowText, gf, expectedCols);
            if (row.length > MAX_INTERACTIVE_DIM) {
                throw new IllegalArgumentException("Matris sutun sayisi siniri asildi (en fazla " + MAX_INTERACTIVE_DIM + ")");
            }
            if (expectedCols == -1) {
                expectedCols = row.length;
            } else if (row.length != expectedCols) {
                throw new IllegalArgumentException(
                    "Satir " + (i + 1) + " sutun sayisi uyumsuz: beklenen " + expectedCols + ", gelen " + row.length);
            }
            rows.add(row);
        }
        return rows.toArray(new int[0][]);
    }

    private static int[] parseMatrixRow(String rowText, GF2m gf, int expectedCols) {
        if (rowText.contains(",")) {
            return parseTokens(rowText.split(",", -1), rowText, gf);
        }
        if (expectedCols == 1) {
            return parseTokens(new String[] { rowText }, rowText, gf);
        }
        if (rowText.contains("+") || rowText.contains("^")) {
            try {
                int single = GF2m.parse(rowText);
                gf.validateElement(single);
                return new int[] { single };
            } catch (IllegalArgumentException ignored) {
                // Fall through to whitespace split for multi-column rows like "x^2 x+1"
            }
        }
        return parseTokens(rowText.trim().split("\\s+"), rowText, gf);
    }

    private static int[] parseTokens(String[] tokens, String rowText, GF2m gf) {
        int[] row = new int[tokens.length];
        for (int j = 0; j < tokens.length; j++) {
            String cell = tokens[j].trim();
            if (cell.isEmpty()) {
                throw new IllegalArgumentException("Matris satirinda bos hucre var: \"" + rowText + "\"");
            }
            int val = GF2m.parse(cell);
            gf.validateElement(val);
            row[j] = val;
        }
        return row;
    }

    private static void printMatrix(GF2m gf, String title, int[][] M, PrintStream out) {
        out.println("\n" + title + " [Hex | Polinom]:");
        int rows = M.length;
        int cols = M[0].length;
        String[][] hexCells = new String[rows][cols];
        String[][] polyCells = new String[rows][cols];
        int hexW = 4;
        int polyW = 4;
        for (int i = 0; i < rows; i++) {
            for (int j = 0; j < cols; j++) {
                hexCells[i][j] = gf.formatHex(M[i][j]);
                polyCells[i][j] = gf.formatPoly(M[i][j]);
                hexW = Math.max(hexW, hexCells[i][j].length());
                polyW = Math.max(polyW, polyCells[i][j].length());
            }
        }
        for (int i = 0; i < rows; i++) {
            StringBuilder left = new StringBuilder("  [");
            StringBuilder right = new StringBuilder("[");
            for (int j = 0; j < cols; j++) {
                if (j > 0) {
                    left.append("  ");
                    right.append(" | ");
                }
                left.append(String.format("%-" + hexW + "s", hexCells[i][j]));
                right.append(String.format("%-" + polyW + "s", polyCells[i][j]));
            }
            left.append("]   ").append(right).append("]");
            out.println(left);
        }
    }

    private static void cmdDemo(PrintStream out) {
        out.println("=== BLM 323 Hafta 3: GF(2^3) (1 + x + x^3) ===");
        cmdElements(GF2m.fromString("1 + x + x^3"), false, out);
        out.println();
        cmdMul(GF2m.fromString("1 + x + x^3"), "0b110", "0b111", out);

        out.println("\n=== BLM 323 Hafta 4: GF(2^4) (x^4 + x + 1) S-Box (x -> x^-1 ve x -> x^7) ===");
        GF2m gf4 = GF2m.fromString("x^4 + x + 1");
        StringBuilder invLine = new StringBuilder("x^-1: ");
        StringBuilder pow7Line = new StringBuilder("x^7 : ");
        for (int x = 0; x < 16; x++) {
            int inv = (x == 0) ? 0 : gf4.inverse(x);
            int p7 = gf4.pow(x, 7);
            invLine.append(gf4.formatHex(inv)).append(x < 15 ? " " : "");
            pow7Line.append(gf4.formatHex(p7)).append(x < 15 ? " " : "");
        }
        out.println(invLine);
        out.println(pow7Line);

        out.println("\n=== BLM 323 Hafta 8: AES GF(2^8) (0x11B) Carpim & 4x4 MixColumns ===");
        cmdMul(GF2m.fromString("0x11B"), "0x57", "0x83", out);
        out.println();
        cmdMatMul("0x11B",
            "0x02,0x03,0x01,0x01;0x01,0x02,0x03,0x01;0x01,0x01,0x02,0x03;0x03,0x01,0x01,0x02",
            "0x87,0xF2,0x4D,0x97;0x6E,0x4C,0x90,0xEC;0x46,0xE7,0x4A,0xC3;0xA6,0x8C,0xD8,0x95",
            out);
    }

    // -------------------------------------------------------------------------
    // Interactive Menu Mode
    // -------------------------------------------------------------------------

    private static int runInteractive(InputStream in, PrintStream out, PrintStream err) {
        BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
        GF2m activeField = GF2m.fromString(DEFAULT_POLY);
        int activeGen = activeField.findPrimitiveElement();

        while (true) {
            out.println("\n================================================================");
            out.println("Aktif Cisim: " + activeField
                + " | Primitive: " + (activeField.isPrimitive() ? "Evet" : "Hayir")
                + " | Uretec g = " + activeField.formatPoly(activeGen));
            out.println("================================================================");
            out.println("1) Indirgenemez Polinom Sec / Degistir");
            out.println("2) GF(2^m) Elemanlarini Uret (Ister 1)");
            out.println("3) Iki Elemanin Carpimi (Ister 2)");
            out.println("4) Iki Matrisin Carpimi (Ister 3)");
            out.println("5) Ders (BLM 323) & AES Hazir Ornekleri");
            out.println("0) Cikis");
            out.print("Seciminiz: ");
            out.flush();

            String choice = readLineSafe(reader);
            if (choice == null) {
                return 0;
            }
            choice = choice.trim().toLowerCase(Locale.ROOT);
            if (choice.isEmpty()) {
                continue;
            }

            try {
                switch (choice) {
                    case "1" -> {
                        GF2m updated = interactiveSelectField(reader, activeField, out);
                        if (!updated.equals(activeField)) {
                            activeField = updated;
                            activeGen = activeField.findPrimitiveElement();
                        }
                    }
                    case "2" -> interactiveElements(reader, activeField, out);
                    case "3" -> interactiveMultiply(reader, activeField, out);
                    case "4" -> interactiveMatMul(reader, activeField, out);
                    case "5" -> cmdDemo(out);
                    case "0", "q", "exit" -> {
                        out.println("Cikiliyor...");
                        return 0;
                    }
                    default -> err.println("Gecersiz secim: " + choice);
                }
            } catch (IllegalArgumentException | IllegalStateException | ArithmeticException e) {
                err.println("Hata: " + e.getMessage());
            } catch (EOFExceptionSignal e) {
                return 0;
            }
        }
    }

    private static GF2m interactiveSelectField(BufferedReader reader, GF2m current, PrintStream out) {
        out.println("Hazir polinomlar: [a] x^3 + x + 1 | [b] x^4 + x + 1 | [c] x^8 + x^4 + x^3 + x + 1 (AES)");
        out.print("Polinom (ornek: x^4 + x + 1, 0x11B, 0b1011) [Enter = degistirme]: ");
        out.flush();
        String line = readLineOrSignal(reader);
        if (line.isEmpty()) {
            return current;
        }
        String expr = switch (line.toLowerCase(Locale.ROOT)) {
            case "a" -> "x^3 + x + 1";
            case "b" -> "x^4 + x + 1";
            case "c" -> "x^8 + x^4 + x^3 + x + 1";
            default -> line;
        };
        GF2m next = GF2m.fromString(expr);
        out.println("Aktif cisim guncellendi: " + next);
        return next;
    }

    private static void interactiveElements(BufferedReader reader, GF2m gf, PrintStream out) {
        if (gf.getDegree() > GF2m.MAX_ENUMERABLE_DEGREE) {
            throw new IllegalStateException(
                "2^" + gf.getDegree() + " eleman listelenemez (sinir: m <= " + GF2m.MAX_ENUMERABLE_DEGREE + ")");
        }
        boolean showAll = true;
        if (gf.getDegree() > 8) {
            out.print("2^" + gf.getDegree() + " = " + gf.getOrder()
                + " eleman var. Tumu yazdirilsin mi? (e/h) [varsayilan h]: ");
            out.flush();
            String ans = readLineOrSignal(reader);
            showAll = ans.equalsIgnoreCase("e") || ans.equalsIgnoreCase("evet");
        }
        cmdElements(gf, showAll, out);
    }

    private static void interactiveMultiply(BufferedReader reader, GF2m gf, PrintStream out) {
        out.print("1. eleman (a) [polinom / 0x.. / 0b.. / ondalik]: ");
        out.flush();
        String aExpr = readLineOrSignal(reader);
        out.print("2. eleman (b) [polinom / 0x.. / 0b.. / ondalik]: ");
        out.flush();
        String bExpr = readLineOrSignal(reader);
        cmdMul(gf, aExpr, bExpr, out);
    }

    private static void interactiveMatMul(BufferedReader reader, GF2m activeField, PrintStream out) {
        out.print("Indirgenemez polinom [Enter = aktif (" + GF2m.formatPolyStatic(activeField.getPoly()) + ")]: ");
        out.flush();
        String polyLine = readLineOrSignal(reader);
        GF2m gf = polyLine.isEmpty() ? activeField : GF2m.fromString(polyLine);

        out.print("A matrisi boyutlari (satir sutun, orn: 2 2): ");
        out.flush();
        String dimsLine = readLineOrSignal(reader);
        String[] dimParts = dimsLine.split("\\s+");
        if (dimParts.length != 2) {
            throw new IllegalArgumentException("Iki tam sayi girin (satir sutun)");
        }
        int rowsA = parseDimension(dimParts[0], "A satir sayisi");
        int colsA = parseDimension(dimParts[1], "A sutun sayisi");

        out.println("A matrisi satirlarini girin (hucreler bosluk veya ',' ile ayrilir):");
        int[][] A = readInteractiveMatrix(reader, gf, rowsA, colsA, "A", out);

        out.print("B matrisi sutun sayisi (satir sayisi = " + colsA + "): ");
        out.flush();
        int colsB = parseDimension(readLineOrSignal(reader), "B sutun sayisi");

        out.println("B matrisi satirlarini girin (" + colsA + "x" + colsB + "):");
        int[][] B = readInteractiveMatrix(reader, gf, colsA, colsB, "B", out);

        int[][] C = gf.multiplyMatrices(A, B);
        out.println("\nCisim: " + gf);
        printMatrix(gf, "Matris A (" + rowsA + "x" + colsA + ")", A, out);
        printMatrix(gf, "Matris B (" + colsA + "x" + colsB + ")", B, out);
        printMatrix(gf, "Sonuc C = A * B (" + rowsA + "x" + colsB + ")", C, out);
    }

    private static int[][] readInteractiveMatrix(
        BufferedReader reader, GF2m gf, int rows, int cols, String name, PrintStream out
    ) {
        int[][] M = new int[rows][];
        for (int i = 0; i < rows; i++) {
            out.print("  " + name + "[" + (i + 1) + "/" + rows + "]: ");
            out.flush();
            String rowText = readLineOrSignal(reader);
            int[] parsed = parseMatrixRow(rowText, gf, cols);
            if (parsed.length != cols) {
                throw new IllegalArgumentException(
                    name + " satir " + (i + 1) + " icin " + cols + " eleman bekleniyordu, " + parsed.length + " girildi");
            }
            M[i] = parsed;
        }
        return M;
    }

    private static int parseDimension(String text, String label) {
        try {
            int val = Integer.parseInt(text.trim());
            if (val <= 0 || val > MAX_INTERACTIVE_DIM) {
                throw new IllegalArgumentException(
                    label + " [1, " + MAX_INTERACTIVE_DIM + "] araliginda olmali: " + val);
            }
            return val;
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(label + " gecersiz tam sayi: \"" + text + "\"", e);
        }
    }

    private static String readLineSafe(BufferedReader reader) {
        try {
            return reader.readLine();
        } catch (IOException e) {
            return null;
        }
    }

    private static String readLineOrSignal(BufferedReader reader) {
        String line = readLineSafe(reader);
        if (line == null) {
            throw new EOFExceptionSignal();
        }
        return line.trim();
    }

    private static final class EOFExceptionSignal extends RuntimeException {
    }
}
