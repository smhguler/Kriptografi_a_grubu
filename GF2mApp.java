import javax.swing.*;
import java.awt.*;
import java.util.ArrayList;
import java.util.List;

/**
 * GF(2^m) sonlu cismi uygulamasi.
 *
 * 1) Girilen indirgenemez polinom altinda GF(2^m) elemanlarini uretir.
 * 2) Iki elemanin carpimini bulur.
 * 3) Iki matrisin GF(2^m) uzerinde carpimini yapar.
 * 4) Hepsi bir Swing arayuzu uzerinden calisir.
 *
 * Polinomlar long icinde bit dizisi olarak tutulur: i. bit = x^i katsayisi.
 *   x^3 + x + 1 -> 0b1011 -> 11
 *
 * Giris bicimleri (polinom, eleman, matris girdisi):
 *   x^8+x^4+x^3+x+1   polinom
 *   0x11B             onaltilik
 *   0b100011011       ikilik
 *   283               onluk
 */
public class GF2mApp {

    // =====================================================================
    //  GF(2)[x] ve GF(2^m) islemleri
    // =====================================================================

    /** Polinomun derecesi; sifir polinom icin -1. */
    static int deg(long a) {
        return 63 - Long.numberOfLeadingZeros(a);
    }

    /** a mod f (polinom bolmesinden kalan). */
    static long mod(long a, long f) {
        int df = deg(f);
        while (deg(a) >= df) {
            a ^= f << (deg(a) - df);
        }
        return a;
    }

    /** GF(2^m) carpimi: (a * b) mod f, kaydir-ve-topla yontemi. */
    static long multiply(long a, long b, long f) {
        int m = deg(f);
        a = mod(a, f);
        b = mod(b, f);
        long result = 0;
        while (b != 0) {
            if ((b & 1) != 0) {
                result ^= a;              // GF(2)'de toplama = XOR
            }
            b >>>= 1;
            a <<= 1;                      // a = a * x
            if (((a >>> m) & 1) != 0) {
                a ^= f;                   // derece m olduysa f ile indirge
            }
        }
        return result;
    }

    /** GF(2^m) toplamasi. */
    static long add(long a, long b) {
        return a ^ b;
    }

    static long gcd(long a, long b) {
        while (b != 0) {
            long r = mod(a, b);
            a = b;
            b = r;
        }
        return a;
    }

    /** x^(2^k) mod f */
    static long xPow2k(int k, long f) {
        long r = mod(2L, f);
        for (int i = 0; i < k; i++) {
            r = multiply(r, r, f);
        }
        return r;
    }

    static List<Integer> primeFactors(int n) {
        List<Integer> ps = new ArrayList<>();
        for (int p = 2; p * p <= n; p++) {
            if (n % p == 0) {
                ps.add(p);
                while (n % p == 0) n /= p;
            }
        }
        if (n > 1) ps.add(n);
        return ps;
    }

    /** Rabin indirgenemezlik testi (GF(2) uzerinde). */
    static boolean isIrreducible(long f) {
        int n = deg(f);
        if (n <= 0) return false;
        if (n == 1) return true;
        long x = 2L;
        for (int p : primeFactors(n)) {
            long h = xPow2k(n / p, f) ^ x;
            if (gcd(f, h) != 1) return false;
        }
        return xPow2k(n, f) == mod(x, f);
    }

    /** Iki matrisin GF(2^m) uzerinde carpimi. */
    static long[][] matrixMultiply(long[][] A, long[][] B, long f) {
        int n = A.length, k = A[0].length, p = B[0].length;
        if (B.length != k) {
            throw new IllegalArgumentException(
                "Boyutlar uyumsuz: A " + n + "×" + k + ", B " + B.length + "×" + p
                + ". Çarpım için A'nın sütun sayısı (" + k + ") B'nin satır sayısına (" + B.length
                + ") eşit olmalı.");
        }
        long[][] C = new long[n][p];
        for (int i = 0; i < n; i++) {
            for (int j = 0; j < p; j++) {
                long sum = 0;
                for (int t = 0; t < k; t++) {
                    sum = add(sum, multiply(A[i][t], B[t][j], f));
                }
                C[i][j] = sum;
            }
        }
        return C;
    }

    // =====================================================================
    //  Ayristirma ve yazdirma
    // =====================================================================

    static String toPoly(long a) {
        if (a == 0) return "0";
        StringBuilder sb = new StringBuilder();
        for (int i = deg(a); i >= 0; i--) {
            if (((a >>> i) & 1) == 0) continue;
            if (sb.length() > 0) sb.append(" + ");
            if (i == 0) sb.append("1");
            else if (i == 1) sb.append("x");
            else sb.append("x^").append(i);
        }
        return sb.toString();
    }

    static String toBin(long a, int width) {
        String s = Long.toBinaryString(a);
        StringBuilder sb = new StringBuilder();
        for (int i = s.length(); i < width; i++) sb.append('0');
        return sb.append(s).toString();
    }

    static String toHex(long a) {
        return "0x" + Long.toHexString(a).toUpperCase();
    }

    /** Polinom / 0x hex / 0b ikilik / onluk girdiyi sayiya cevirir. */
    static long parse(String s) {
        String shown = s.trim();
        String t = superscriptsToCaret(shown.toLowerCase().replaceAll("\\s+", ""));
        if (t.isEmpty()) throw new IllegalArgumentException("Boş girdi.");
        if (t.startsWith("-")) throw new IllegalArgumentException("Negatif değer olamaz: \"" + shown + "\"");
        long v;
        try {
            if (t.startsWith("0x")) v = Long.parseLong(t.substring(2), 16);
            else if (t.startsWith("0b")) v = Long.parseLong(t.substring(2), 2);
            else if (t.contains("x")) return parsePoly(t);
            else v = Long.parseLong(t);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Geçersiz girdi: \"" + shown + "\". Polinom (x^3+x+1), "
                    + "onaltılık (0xB), ikilik (0b1011) ya da onluk (11) yaz.");
        }
        if (v < 0 || deg(v) > 62) {
            throw new IllegalArgumentException("Değer çok büyük: \"" + shown + "\" (en fazla 63 bit).");
        }
        return v;
    }

    /**
     * "1011" gibi yalnizca 0/1'den olusan girdi onluk sayi olarak okunur (bin on bir).
     * Kullanici ikilik yazmak istemis olabilir; hata mesajina bunu hatirlatan bir not ekler.
     */
    static String binaryHint(String s) {
        String t = s.trim();
        if (t.length() > 1 && t.matches("[01]+")) {
            return "\nNot: \"" + t + "\" onluk sayı olarak okundu. İkilik yazmak istediysen 0b öneki kullan: 0b" + t;
        }
        return "";
    }

    /** x⁴ gibi ust simgeleri x^4 bicimine cevirir. */
    private static String superscriptsToCaret(String t) {
        String sup = "⁰¹²³⁴⁵⁶⁷⁸⁹";
        StringBuilder sb = new StringBuilder();
        boolean inSup = false;
        for (char c : t.toCharArray()) {
            int d = sup.indexOf(c);
            if (d >= 0) {
                if (!inSup) sb.append('^');
                sb.append((char) ('0' + d));
                inSup = true;
            } else {
                sb.append(c);
                inSup = false;
            }
        }
        return sb.toString();
    }

    private static long parsePoly(String t) {
        if (t.startsWith("+") || t.endsWith("+") || t.contains("++")) {
            throw new IllegalArgumentException("Polinomda eksik terim var: \"" + t
                    + "\". Her + işaretinin iki yanında bir terim olmalı.");
        }
        long r = 0;
        for (String term : t.split("\\+")) {
            int e;
            if (term.equals("1")) e = 0;
            else if (term.equals("0")) continue;
            else if (term.equals("x")) e = 1;
            else if (term.startsWith("x^")) {
                try {
                    e = Integer.parseInt(term.substring(2));
                } catch (NumberFormatException ex) {
                    throw new IllegalArgumentException("Geçersiz üs: \"" + term + "\". Üs bir tam sayı olmalı, örneğin x^3.");
                }
            } else {
                throw new IllegalArgumentException("Geçersiz terim: \"" + term
                        + "\". GF(2)'de katsayı yalnızca 0 ya da 1 olur; terimleri 1, x ya da x^k biçiminde yaz.");
            }
            if (e < 0 || e > 62) throw new IllegalArgumentException("Üs 0 ile 62 arasında olmalı: " + term);
            if (((r >>> e) & 1) != 0) {
                throw new IllegalArgumentException("\"" + term + "\" terimi iki kez yazılmış. GF(2)'de "
                        + term + " + " + term + " = 0 olur; terimi bir kez yaz.");
            }
            r |= 1L << e;
        }
        return r;
    }

    // =====================================================================
    //  1) Eleman uretimi
    // =====================================================================

    static String generateElements(long f) {
        int m = deg(f);
        if (m > 12) {
            return "m = " + m + " icin 2^" + m + " eleman var, listelemek icin cok fazla.\n"
                 + "Listeleme m <= 12 icin yapilir.";
        }
        int size = 1 << m;
        StringBuilder sb = new StringBuilder();
        sb.append("Indirgenemez polinom f(x) = ").append(toPoly(f)).append('\n');
        sb.append("GF(2^").append(m).append(") eleman sayisi: ").append(size).append("\n\n");

        // x'in kuvvetleri: x^0, x^1, ... (x^i mod f)
        List<Long> powers = new ArrayList<>();
        long cur = 1;
        do {
            powers.add(cur);
            cur = multiply(cur, 2L, f);
        } while (cur != 1 && cur != 0 && powers.size() < size);
        boolean primitive = powers.size() == size - 1;

        // eleman -> us (log) tablosu; x'in kuvveti olmayanlar -1
        int[] log = new int[size];
        java.util.Arrays.fill(log, -1);
        for (int i = 0; i < powers.size(); i++) log[(int) (long) powers.get(i)] = i;

        int hexW = Math.max(3, (m + 3) / 4 + 2);
        int binW = Math.max(6, 2 * m);
        int polyW = Math.max(7, 5 * m);
        String fmt = "%-" + hexW + "s  %-5s  %-" + binW + "s  %-" + polyW + "s  %s%n";
        String line = "-".repeat(hexW + 5 + binW + polyW + 16) + "\n";

        // 1) Deger sirasina gore tablo: Hex | Dec | Binary | Polinom | x^i
        sb.append(String.format(fmt, "Hex", "Dec", "Binary", "Polinom", "Us"));
        sb.append(line);
        for (int e = 0; e < size; e++) {
            String hex = Integer.toHexString(e).toUpperCase();
            String bin = String.join(" ", toBin(e, m).split(""));
            String us = e == 0 ? "0" : (log[e] >= 0 ? "x^" + log[e] : "-");
            sb.append(String.format(fmt, hex, e, bin, toPoly(e), us));
            if (m >= 2 && (e + 1) % 4 == 0 && e + 1 < size) sb.append(line);
        }

        // 2) Kuvvet sirasina gore: x^i = ... (hex, binary)
        sb.append("\nx'in kuvvetleri (x^").append(m).append(" = ")
          .append(toPoly(f ^ (1L << m))).append(" kurali ile):\n");
        sb.append(line);
        for (int i = 0; i < powers.size(); i++) {
            long e = powers.get(i);
            sb.append(String.format("%-6s = %-" + polyW + "s  %-" + hexW + "s  %s%n",
                    "x^" + i, toPoly(e), Long.toHexString(e).toUpperCase(),
                    String.join(" ", toBin(e, m).split(""))));
        }
        sb.append(String.format("%-6s = 1   (x^%d = x^0, dongu kapandi)%n",
                "x^" + powers.size(), powers.size()));

        if (primitive) {
            sb.append("\nf primitif: x'in kuvvetleri sifir disindaki tum ")
              .append(size - 1).append(" elemani uretti.");
        } else {
            sb.append("\nNot: f indirgenemez ama primitif degil. x'in mertebesi ")
              .append(powers.size()).append(", bu yuzden kuvvetleri tum elemanlari uretmez (\"-\" olanlar).");
        }
        return sb.toString();
    }

    // =====================================================================
    //  Matris ayristirma / yazdirma
    // =====================================================================

    static long[][] parseMatrix(String text, long f, String name) {
        List<long[]> rows = new ArrayList<>();
        int m = deg(f);
        for (String line : text.split("\\R")) {
            if (line.trim().isEmpty()) continue;
            String[] parts = line.trim().split("[,;\\s]+");
            long[] row = new long[parts.length];
            for (int i = 0; i < parts.length; i++) {
                String where = name + " matrisinin " + (rows.size() + 1) + ". satır " + (i + 1) + ". sütunu";
                long v;
                try {
                    v = parse(parts[i]);
                } catch (IllegalArgumentException ex) {
                    throw new IllegalArgumentException(where + ": " + ex.getMessage());
                }
                row[i] = checkElement(v, m, where + " (" + parts[i] + ")");
            }
            if (!rows.isEmpty() && rows.get(0).length != row.length) {
                throw new IllegalArgumentException(name + " matrisinin satırları eşit uzunlukta değil: 1. satırda "
                        + rows.get(0).length + ", " + (rows.size() + 1) + ". satırda " + row.length + " eleman var.");
            }
            rows.add(row);
        }
        if (rows.isEmpty()) throw new IllegalArgumentException(name + " matrisi boş. En az bir satır gir.");
        return rows.toArray(new long[0][]);
    }

    static long checkElement(long v, int m, String what) {
        if (v < 0 || deg(v) >= m) {
            throw new IllegalArgumentException(what + " GF(2^" + m + ") elemanı değil: derecesi "
                    + deg(v) + ", ama " + (m - 1) + " veya daha küçük olmalı.");
        }
        return v;
    }

    static String formatMatrix(long[][] M) {
        StringBuilder sb = new StringBuilder();
        sb.append("Onaltilik:\n");
        for (long[] row : M) {
            for (long v : row) sb.append(String.format("%-8s", toHex(v)));
            sb.append('\n');
        }
        sb.append("\nPolinom:\n");
        for (long[] row : M) {
            sb.append("[ ");
            for (int j = 0; j < row.length; j++) {
                if (j > 0) sb.append(" | ");
                sb.append(toPoly(row[j]));
            }
            sb.append(" ]\n");
        }
        return sb.toString();
    }

    // =====================================================================
    //  4) Arayuz
    // =====================================================================

    private long f;                      // gecerli indirgenemez polinom
    private final JLabel status = new JLabel();

    private void buildUi() {
        JFrame frame = new JFrame("GF(2^m) Sonlu Cisim Uygulamasi");
        frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        Font mono = new Font(Font.MONOSPACED, Font.PLAIN, 14);

        // --- Ust panel: m ve polinom girisi ---
        JTextField mField = new JTextField("8", 3);
        JTextField polyField = new JTextField("x^8+x^4+x^3+x+1", 25);
        JButton setBtn = new JButton("Polinomu Ayarla");
        JPanel top = new JPanel(new FlowLayout(FlowLayout.LEFT));
        top.add(new JLabel("m:"));
        top.add(mField);
        top.add(new JLabel("Indirgenemez polinom f(x):"));
        top.add(polyField);
        top.add(setBtn);
        top.add(status);

        Runnable setPoly = () -> {
            try {
                int mm;
                try {
                    mm = Integer.parseInt(mField.getText().trim());
                } catch (NumberFormatException ex) {
                    throw new IllegalArgumentException("m pozitif bir tam sayı olmalı.");
                }
                if (mm < 1 || mm > 62) throw new IllegalArgumentException("m, 1 ile 62 arasında olmalı.");
                long p = parse(polyField.getText());
                if (deg(p) != mm) {
                    throw new IllegalArgumentException("Uyuşmazlık: m = " + mm + " ama " + toPoly(p)
                            + " polinomunun derecesi " + deg(p) + ". Polinomun derecesi m olmalı."
                            + binaryHint(polyField.getText()));
                }
                if (!isIrreducible(p)) {
                    error(frame, toPoly(p) + " indirgenebilir bir polinom (Rabin testi).\nLutfen indirgenemez bir polinom girin.");
                    return;
                }
                f = p;
                status.setText("  Aktif: GF(2^" + deg(f) + "), f(x) = " + toPoly(f));
            } catch (IllegalArgumentException ex) {
                error(frame, ex.getMessage());
            }
        };
        setBtn.addActionListener(e -> setPoly.run());
        polyField.addActionListener(e -> setPoly.run());
        mField.addActionListener(e -> setPoly.run());

        JTabbedPane tabs = new JTabbedPane();

        // --- Sekme 1: Elemanlar ---
        JTextArea elemOut = new JTextArea();
        elemOut.setFont(mono);
        elemOut.setEditable(false);
        JButton genBtn = new JButton("Elemanlari Uret");
        genBtn.addActionListener(e -> elemOut.setText(generateElements(f)));
        JPanel p1 = new JPanel(new BorderLayout(5, 5));
        p1.add(wrapLeft(genBtn), BorderLayout.NORTH);
        p1.add(new JScrollPane(elemOut), BorderLayout.CENTER);
        tabs.addTab("1) Elemanlar", p1);

        // --- Sekme 2: Iki elemanin carpimi ---
        JTextField aField = new JTextField("x^6+x^4+x^2+x+1", 20);
        JTextField bField = new JTextField("x^7+x+1", 20);
        JTextArea mulOut = new JTextArea();
        mulOut.setFont(mono);
        mulOut.setEditable(false);
        JButton mulBtn = new JButton("Carp");
        mulBtn.addActionListener(e -> {
            try {
                int m = deg(f);
                long a = checkElement(parse(aField.getText()), m, "a");
                long b = checkElement(parse(bField.getText()), m, "b");
                long c = multiply(a, b, f);
                mulOut.setText(
                    "f(x)  = " + toPoly(f) + "\n\n"
                  + "a     = " + toPoly(a) + "   (" + toHex(a) + ", " + toBin(a, m) + ")\n"
                  + "b     = " + toPoly(b) + "   (" + toHex(b) + ", " + toBin(b, m) + ")\n"
                  + "a * b = " + toPoly(c) + "   (" + toHex(c) + ", " + toBin(c, m) + ")\n");
            } catch (IllegalArgumentException ex) {
                error(frame, ex.getMessage());
            }
        });
        JPanel in2 = new JPanel(new FlowLayout(FlowLayout.LEFT));
        in2.add(new JLabel("a ="));
        in2.add(aField);
        in2.add(new JLabel("b ="));
        in2.add(bField);
        in2.add(mulBtn);
        JPanel p2 = new JPanel(new BorderLayout(5, 5));
        p2.add(in2, BorderLayout.NORTH);
        p2.add(new JScrollPane(mulOut), BorderLayout.CENTER);
        tabs.addTab("2) Carpim", p2);

        // --- Sekme 3: Matris carpimi ---
        JTextArea matA = new JTextArea("0x02 0x03\n0x01 0x01", 6, 25);
        JTextArea matB = new JTextArea("0x57\n0x83", 6, 25);
        JTextArea matOut = new JTextArea(8, 50);
        for (JTextArea t : new JTextArea[]{matA, matB, matOut}) t.setFont(mono);
        matOut.setEditable(false);
        JButton matBtn = new JButton("Matrisleri Carp");
        matBtn.addActionListener(e -> {
            try {
                long[][] A = parseMatrix(matA.getText(), f, "A");
                long[][] B = parseMatrix(matB.getText(), f, "B");
                long[][] C = matrixMultiply(A, B, f);
                matOut.setText("C = A x B  (" + C.length + "x" + C[0].length + ")\n\n" + formatMatrix(C));
            } catch (IllegalArgumentException ex) {
                error(frame, ex.getMessage());
            }
        });
        JPanel mats = new JPanel(new GridLayout(1, 2, 10, 0));
        mats.add(titled(new JScrollPane(matA), "A matrisi"));
        mats.add(titled(new JScrollPane(matB), "B matrisi"));
        JPanel north3 = new JPanel(new BorderLayout(5, 5));
        north3.add(new JLabel("Her satir ayri satira; elemanlar bosluk veya virgulle ayrilir. "
                + "Polinom bosluksuz yazilir (x^2+1), ya da 0x05 / 5 / 0b101."), BorderLayout.NORTH);
        north3.add(mats, BorderLayout.CENTER);
        north3.add(wrapLeft(matBtn), BorderLayout.SOUTH);
        JPanel p3 = new JPanel(new BorderLayout(5, 5));
        p3.add(north3, BorderLayout.NORTH);
        p3.add(titled(new JScrollPane(matOut), "Sonuc"), BorderLayout.CENTER);
        tabs.addTab("3) Matris Carpimi", p3);

        frame.setLayout(new BorderLayout(5, 5));
        frame.add(top, BorderLayout.NORTH);
        frame.add(tabs, BorderLayout.CENTER);
        frame.setSize(950, 650);
        frame.setLocationRelativeTo(null);

        setPoly.run();                   // varsayilan polinomu (AES) ayarla
        frame.setVisible(true);
    }

    private static JPanel wrapLeft(JComponent c) {
        JPanel p = new JPanel(new FlowLayout(FlowLayout.LEFT));
        p.add(c);
        return p;
    }

    private static JComponent titled(JComponent c, String title) {
        c.setBorder(BorderFactory.createTitledBorder(title));
        return c;
    }

    private static void error(Component parent, String msg) {
        JOptionPane.showMessageDialog(parent, msg, "Hata", JOptionPane.ERROR_MESSAGE);
    }

    public static void main(String[] args) {
        if (args.length > 0 && args[0].equals("--test")) {
            selfTest();
            return;
        }
        SwingUtilities.invokeLater(() -> new GF2mApp().buildUi());
    }

    // =====================================================================
    //  Konsol testi:  java GF2mApp --test
    // =====================================================================

    static void selfTest() {
        long aes = parse("x^8+x^4+x^3+x+1");
        System.out.println("AES polinomu indirgenemez mi: " + isIrreducible(aes));
        // FIPS-197 ornegi: {57} * {83} = {C1}
        System.out.println("0x57 * 0x83 = " + toHex(multiply(0x57, 0x83, aes)) + "  (beklenen 0xC1)");
        // AES MixColumns: [02 03 01 01] * [db 13 53 45]^T = 8e
        long[][] A = {{2, 3, 1, 1}};
        long[][] B = {{0xdb}, {0x13}, {0x53}, {0x45}};
        System.out.println("MixColumns satiri = " + toHex(matrixMultiply(A, B, aes)[0][0]) + "  (beklenen 0x8E)");
        System.out.println();
        System.out.println(generateElements(parse("x^4+x+1")));
        System.out.println();
        System.out.println(generateElements(parse("x^4+x^3+x^2+x+1")));
    }
}
