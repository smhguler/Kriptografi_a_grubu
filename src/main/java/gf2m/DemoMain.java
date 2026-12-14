package gf2m;

/**
 * CLI Demo for GF(2^m) Requirements 1, 2, and 3.
 */
public final class DemoMain {

    public static void main(String[] args) {
        demoElementsGF2_3();
        demoMultiplyAES();
        demoMixColumnsMatrix();
    }

    private static void demoElementsGF2_3() {
        System.out.println("=== 1. GF(2^3) Eleman Uretimi (P(x) = x^3 + x + 1) ===");
        GF2m gf = GF2m.fromString("x^3 + x + 1");
        System.out.println("Cisim: " + gf + " | Primitive: " + gf.isPrimitive());

        int[] elements = gf.generateElements();
        System.out.printf("%-4s %-8s %-6s %-16s%n", "#", "Binary", "Hex", "Polinom");
        System.out.println("---------------------------------------");
        for (int e : elements) {
            System.out.printf("%-4d %-8s %-6s %-16s%n",
                e, gf.formatBinary(e), gf.formatHex(e), gf.formatPoly(e));
        }

        int gen = gf.findPrimitiveElement();
        int[] powers = gf.generatePowers(gen);
        System.out.println("\nUretec g = " + gf.formatPoly(gen) + " kuvvet tablosu:");
        for (int i = 0; i < powers.length; i++) {
            System.out.printf("  g^%d = %-12s (%s)%n",
                i, gf.formatPoly(powers[i]), gf.formatBinary(powers[i]));
        }
        System.out.println();
    }

    private static void demoMultiplyAES() {
        System.out.println("=== 2. GF(2^8) Eleman Carpimi (AES P(x) = x^8 + x^4 + x^3 + x + 1) ===");
        GF2m aes = GF2m.fromString("x^8 + x^4 + x^3 + x + 1");
        int a = GF2m.parse("0x57");
        int b = GF2m.parse("0x83");
        int prod = aes.multiply(a, b);
        System.out.printf("%s * %s = %s (%s)%n",
            aes.formatHex(a), aes.formatHex(b), aes.formatHex(prod), aes.formatPoly(prod));

        int x = GF2m.parse("0x53");
        int inv = aes.inverse(x);
        System.out.printf("%s * inv(%s)=%s -> %s%n%n",
            aes.formatHex(x), aes.formatHex(x), aes.formatHex(inv),
            aes.formatHex(aes.multiply(x, inv)));
    }

    private static void demoMixColumnsMatrix() {
        System.out.println("=== 3. GF(2^8) Matris Carpimi (AES MixColumns FIPS 197) ===");
        GF2m aes = GF2m.fromString("0x11B");
        int[][] mixColumns = {
            { 0x02, 0x03, 0x01, 0x01 },
            { 0x01, 0x02, 0x03, 0x01 },
            { 0x01, 0x01, 0x02, 0x03 },
            { 0x03, 0x01, 0x01, 0x02 }
        };
        int[][] stateCol = {
            { 0xDB },
            { 0x13 },
            { 0x53 },
            { 0x45 }
        };
        int[][] result = aes.multiplyMatrices(mixColumns, stateCol);
        System.out.print("MixColumns * [0xDB, 0x13, 0x53, 0x45]^T = [");
        for (int i = 0; i < result.length; i++) {
            System.out.print(aes.formatHex(result[i][0]));
            if (i < result.length - 1) {
                System.out.print(", ");
            }
        }
        System.out.println("]^T");
    }
}
