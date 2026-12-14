package gf2m;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Finite field GF(2^m) arithmetic engine for degrees 1 <= m <= 30.
 * Elements and polynomials are represented as bitmasks in positive ints.
 */
public final class GF2m {

    public static final int MAX_DEGREE = 30;
    public static final int MAX_ENUMERABLE_DEGREE = 20;
    public static final int MAX_INPUT_LENGTH = 512;

    private final int poly;
    private final int degree;
    private final int order;
    private volatile int cachedPrimitiveElement = -1;
    private volatile Boolean cachedIsPrimitive;
    private volatile List<Long> cachedOrderFactors;

    /**
     * Constructs GF(2^m) modulo the given irreducible polynomial bitmask.
     */
    public GF2m(int irreduciblePoly) {
        if (!isIrreducible(irreduciblePoly)) {
            throw new IllegalArgumentException(
                "Polynomial is not irreducible over GF(2) or degree is out of [1, " + MAX_DEGREE + "]: "
                    + formatPolyStatic(irreduciblePoly)
            );
        }
        this.poly = irreduciblePoly;
        this.degree = 31 - Integer.numberOfLeadingZeros(irreduciblePoly);
        this.order = 1 << this.degree;
    }

    /**
     * Parses a polynomial expression (e.g. "x^8 + x^4 + x^3 + x + 1", "0x11B", "0b100011011")
     * and constructs the corresponding GF(2^m) field.
     */
    public static GF2m fromString(String polyExpr) {
        return new GF2m(parse(polyExpr));
    }

    public int getPoly() {
        return poly;
    }

    public int getDegree() {
        return degree;
    }

    public int getOrder() {
        return order;
    }

    /**
     * Validates that {@code a} is a field element in [0, 2^m - 1].
     */
    public void validateElement(int a) {
        if (a < 0 || a >= order) {
            throw new IllegalArgumentException(
                "Element " + a + " is out of range for GF(2^" + degree + ") [0, " + (order - 1) + "]"
            );
        }
    }

    /**
     * Requirement 1: Generates all 2^m elements of GF(2^m) in [0, 2^m - 1].
     */
    public int[] generateElements() {
        if (degree > MAX_ENUMERABLE_DEGREE) {
            throw new IllegalStateException(
                "Cannot enumerate all 2^" + degree + " elements (limit is m <= " + MAX_ENUMERABLE_DEGREE + ")"
            );
        }
        int[] elements = new int[order];
        for (int i = 0; i < order; i++) {
            elements[i] = i;
        }
        return elements;
    }

    /**
     * Generates the multiplicative cycle [g^0, g^1, ..., g^(2^m - 2)] for a non-zero element.
     */
    public int[] generatePowers(int generator) {
        if (degree > MAX_ENUMERABLE_DEGREE) {
            throw new IllegalStateException(
                "Cannot enumerate 2^" + degree + " - 1 powers (limit is m <= " + MAX_ENUMERABLE_DEGREE + ")"
            );
        }
        validateElement(generator);
        if (generator == 0) {
            throw new IllegalArgumentException("0 cannot generate multiplicative powers");
        }
        int count = order - 1;
        int[] powers = new int[count];
        int current = 1;
        for (int i = 0; i < count; i++) {
            powers[i] = current;
            current = multiply(current, generator);
        }
        return powers;
    }

    /**
     * Builds the discrete-logarithm table where log[0] = -1 and log[g^k] = k for 0 <= k < 2^m - 1.
     */
    public int[] buildLogTable(int generator) {
        if (degree > MAX_ENUMERABLE_DEGREE) {
            throw new IllegalStateException(
                "Cannot build log table for m = " + degree + " (limit is m <= " + MAX_ENUMERABLE_DEGREE + ")"
            );
        }
        if (!isGenerator(generator)) {
            throw new IllegalArgumentException(
                "Element " + formatPoly(generator) + " is not a primitive generator of " + this
            );
        }
        int[] log = new int[order];
        log[0] = -1;
        int current = 1;
        for (int k = 0; k < order - 1; k++) {
            log[current] = k;
            current = multiply(current, generator);
        }
        return log;
    }

    public int add(int a, int b) {
        validateElement(a);
        validateElement(b);
        return a ^ b;
    }

    public int subtract(int a, int b) {
        return add(a, b);
    }

    /**
     * Requirement 2: Multiplies two elements in GF(2^m) using shift-and-XOR reduction.
     */
    public int multiply(int a, int b) {
        validateElement(a);
        validateElement(b);
        long la = a;
        long lb = b;
        long lp = poly;
        long highBit = 1L << degree;
        long res = 0L;
        while (lb != 0L) {
            if ((lb & 1L) != 0L) {
                res ^= la;
            }
            la <<= 1;
            if ((la & highBit) != 0L) {
                la ^= lp;
            }
            lb >>>= 1;
        }
        return (int) res;
    }

    /**
     * Reduces an arbitrary non-negative polynomial bitmask modulo P(x).
     */
    public int reduce(long rawPoly) {
        if (rawPoly < 0) {
            throw new IllegalArgumentException("Polynomial bitmask cannot be negative: " + rawPoly);
        }
        return (int) polyMod(rawPoly, poly, degree);
    }

    /**
     * Computes multiplicative inverse of a non-zero element via Extended Euclidean Algorithm in GF(2)[x].
     */
    public int inverse(int a) {
        validateElement(a);
        if (a == 0) {
            throw new ArithmeticException("0 has no multiplicative inverse in GF(2^" + degree + ")");
        }
        if (a == 1) {
            return 1;
        }
        long r0 = poly;
        long r1 = a;
        long t0 = 0L;
        long t1 = 1L;
        while (r1 != 0L) {
            int deg1 = 63 - Long.numberOfLeadingZeros(r1);
            long q = 0L;
            long rem = r0;
            while (rem != 0L && (63 - Long.numberOfLeadingZeros(rem)) >= deg1) {
                int shift = (63 - Long.numberOfLeadingZeros(rem)) - deg1;
                q ^= (1L << shift);
                rem ^= (r1 << shift);
            }
            long tNext = t0 ^ polyMulRaw(q, t1);
            r0 = r1;
            r1 = rem;
            t0 = t1;
            t1 = tNext;
        }
        return (int) polyMod(t0, poly, degree);
    }

    /**
     * Raises {@code base} to {@code exp} (supports negative exponents via multiplicative inverse).
     */
    public int pow(int base, long exp) {
        validateElement(base);
        if (exp == 0L) {
            return 1;
        }
        if (base == 0) {
            if (exp < 0L) {
                throw new ArithmeticException("0 cannot be raised to a negative exponent");
            }
            return 0;
        }
        long orderMinus1 = (1L << degree) - 1L;
        long e;
        if (exp < 0L) {
            base = inverse(base);
            e = -(exp % orderMinus1);
        } else {
            e = exp % orderMinus1;
            if (e == 0L) {
                return 1;
            }
        }
        int result = 1;
        int cur = base;
        while (e > 0L) {
            if ((e & 1L) != 0L) {
                result = multiply(result, cur);
            }
            e >>>= 1;
            if (e > 0L) {
                cur = multiply(cur, cur);
            }
        }
        return result;
    }

    /**
     * Returns true if P(x) is primitive (i.e. x = 0b10 has multiplicative order 2^m - 1).
     */
    public boolean isPrimitive() {
        Boolean cached = cachedIsPrimitive;
        if (cached != null) {
            return cached;
        }
        boolean res = (degree == 1) ? (poly == 0b11) : isGenerator(2);
        cachedIsPrimitive = res;
        return res;
    }

    /**
     * Returns true if {@code g} has full multiplicative order 2^m - 1.
     */
    public boolean isGenerator(int g) {
        validateElement(g);
        if (g == 0) {
            return false;
        }
        long multOrder = (1L << degree) - 1L;
        if (multOrder == 1L) {
            return g == 1;
        }
        List<Long> factors = cachedOrderFactors;
        if (factors == null) {
            factors = primeFactors(multOrder);
            cachedOrderFactors = factors;
        }
        for (long q : factors) {
            if (pow(g, multOrder / q) == 1) {
                return false;
            }
        }
        return true;
    }

    /**
     * Finds the smallest primitive element (generator of GF(2^m)*).
     */
    public int findPrimitiveElement() {
        int cached = cachedPrimitiveElement;
        if (cached != -1) {
            return cached;
        }
        for (int g = 1; g < order; g++) {
            if (isGenerator(g)) {
                cachedPrimitiveElement = g;
                return g;
            }
        }
        throw new IllegalStateException("No primitive element found (unexpected for irreducible field)");
    }

    /**
     * Requirement 3: Multiplies two matrices A (r x k) and B (k x c) over GF(2^m).
     */
    public int[][] multiplyMatrices(int[][] A, int[][] B) {
        int colsA = validateMatrix(A, "A");
        int colsB = validateMatrix(B, "B");
        int rowsA = A.length;
        int rowsB = B.length;
        if (colsA != rowsB) {
            throw new IllegalArgumentException(
                "Matrix dimension mismatch: A is " + rowsA + "x" + colsA + ", B is " + rowsB + "x" + colsB
            );
        }
        int[][] C = new int[rowsA][colsB];
        for (int i = 0; i < rowsA; i++) {
            for (int k = 0; k < colsA; k++) {
                int aik = A[i][k];
                if (aik == 0) {
                    continue;
                }
                for (int j = 0; j < colsB; j++) {
                    int bkj = B[k][j];
                    if (bkj != 0) {
                        C[i][j] ^= multiply(aik, bkj);
                    }
                }
            }
        }
        return C;
    }

    /**
     * Adds two same-dimension matrices over GF(2^m) (element-wise XOR).
     */
    public int[][] addMatrices(int[][] A, int[][] B) {
        int colsA = validateMatrix(A, "A");
        int colsB = validateMatrix(B, "B");
        if (A.length != B.length || colsA != colsB) {
            throw new IllegalArgumentException(
                "Matrix dimension mismatch for addition: " + A.length + "x" + colsA + " vs " + B.length + "x" + colsB
            );
        }
        int[][] C = new int[A.length][colsA];
        for (int i = 0; i < A.length; i++) {
            for (int j = 0; j < colsA; j++) {
                C[i][j] = A[i][j] ^ B[i][j];
            }
        }
        return C;
    }

    private int validateMatrix(int[][] M, String name) {
        if (M == null || M.length == 0) {
            throw new IllegalArgumentException("Matrix " + name + " must be non-null and non-empty");
        }
        if (M[0] == null || M[0].length == 0) {
            throw new IllegalArgumentException("Matrix " + name + " must have non-empty rows");
        }
        int cols = M[0].length;
        for (int i = 0; i < M.length; i++) {
            if (M[i] == null) {
                throw new IllegalArgumentException("Matrix " + name + " has null row at index " + i);
            }
            if (M[i].length != cols) {
                throw new IllegalArgumentException(
                    "Matrix " + name + " is jagged at row " + i + ": expected " + cols + " cols, got " + M[i].length
                );
            }
            for (int j = 0; j < cols; j++) {
                validateElement(M[i][j]);
            }
        }
        return cols;
    }

    // -------------------------------------------------------------------------
    // Exact Rabin Irreducibility Test over GF(2)
    // -------------------------------------------------------------------------

    /**
     * Returns true iff {@code poly} is an irreducible polynomial over GF(2) of degree 1 <= m <= 30.
     */
    public static boolean isIrreducible(int poly) {
        if (poly <= 1) {
            return false;
        }
        int m = 31 - Integer.numberOfLeadingZeros(poly);
        if (m == 1) {
            return true; // x (0b10) and x + 1 (0b11) are both irreducible
        }
        if ((poly & 1) == 0 || (Integer.bitCount(poly) & 1) == 0) {
            return false; // divisible by x or (x + 1)
        }
        long lp = poly;
        // 1. Check x^(2^m) === x (mod P(x))
        long h = 2L;
        for (int i = 0; i < m; i++) {
            h = polyMulMod(h, h, lp, m);
        }
        if (h != 2L) {
            return false;
        }
        // 2. For each distinct prime factor q of m, check gcd(x^(2^(m/q)) - x, P(x)) == 1
        for (long q : primeFactors(m)) {
            int steps = m / (int) q;
            long g = 2L;
            for (int i = 0; i < steps; i++) {
                g = polyMulMod(g, g, lp, m);
            }
            if (polyGcd(g ^ 2L, lp) != 1L) {
                return false;
            }
        }
        return true;
    }

    private static long polyMod(long a, long p, int degP) {
        while (a != 0L) {
            int degA = 63 - Long.numberOfLeadingZeros(a);
            if (degA < degP) {
                break;
            }
            a ^= (p << (degA - degP));
        }
        return a;
    }

    private static long polyMulMod(long a, long b, long p, int degP) {
        long res = 0L;
        long highBit = 1L << degP;
        while (b != 0L) {
            if ((b & 1L) != 0L) {
                res ^= a;
            }
            a <<= 1;
            if ((a & highBit) != 0L) {
                a ^= p;
            }
            b >>>= 1;
        }
        return res;
    }

    private static long polyMulRaw(long a, long b) {
        long res = 0L;
        while (b != 0L) {
            if ((b & 1L) != 0L) {
                res ^= a;
            }
            a <<= 1;
            b >>>= 1;
        }
        return res;
    }

    private static long polyGcd(long a, long b) {
        while (b != 0L) {
            int degB = 63 - Long.numberOfLeadingZeros(b);
            long rem = polyMod(a, b, degB);
            a = b;
            b = rem;
        }
        return a;
    }

    private static List<Long> primeFactors(long n) {
        List<Long> factors = new ArrayList<>();
        for (long d = 2L; d * d <= n; d++) {
            if (n % d == 0L) {
                factors.add(d);
                while (n % d == 0L) {
                    n /= d;
                }
            }
        }
        if (n > 1L) {
            factors.add(n);
        }
        return factors;
    }

    // -------------------------------------------------------------------------
    // Flexible Parser & Formatter
    // -------------------------------------------------------------------------

    /**
     * Parses polynomial strings ("x^3 + x + 1"), hex ("0xB"), binary ("0b1011"), or decimal ("11").
     */
    public static int parse(String input) {
        validateRawInput(input, "Input");
        String s = input.trim();
        if (s.isEmpty()) {
            throw new IllegalArgumentException("Input cannot be empty");
        }
        if (s.startsWith("0x") || s.startsWith("0X")) {
            return parseHex(s.substring(2));
        }
        if (s.startsWith("0b") || s.startsWith("0B")) {
            return parseBinary(s.substring(2));
        }
        if (isAllAsciiDigits(s)) {
            String trimmed = stripLeadingZeros(s);
            if (trimmed.length() > 10) {
                throw new IllegalArgumentException("Decimal value exceeds max degree " + MAX_DEGREE + ": " + truncateForError(s));
            }
            long val = Long.parseLong(trimmed);
            if (val > Integer.MAX_VALUE) {
                throw new IllegalArgumentException("Decimal value exceeds max degree " + MAX_DEGREE + ": " + truncateForError(s));
            }
            return (int) val;
        }
        String[] terms = s.split("\\+", -1);
        int result = 0;
        for (String rawTerm : terms) {
            String term = rawTerm.trim();
            if (term.isEmpty()) {
                throw new IllegalArgumentException("Empty term in polynomial expression: \"" + truncateForError(input) + "\"");
            }
            if (term.equals("0")) {
                continue;
            }
            if (term.equals("1")) {
                result ^= 1;
                continue;
            }
            if (isPolyVar(term)) {
                result ^= (1 << 1);
                continue;
            }
            int caretIdx = term.indexOf('^');
            if (caretIdx >= 0) {
                String[] parts = term.split("\\^", -1);
                if (parts.length != 2) {
                    throw new IllegalArgumentException("Invalid polynomial term \"" + truncateForError(term) + "\" in \"" + truncateForError(input) + "\"");
                }
                String base = parts[0].trim();
                String expStr = parts[1].trim();
                if (!isPolyVar(base) || expStr.isEmpty() || !isAllAsciiDigits(expStr)) {
                    throw new IllegalArgumentException("Invalid exponent in term \"" + truncateForError(term) + "\"");
                }
                String expTrimmed = stripLeadingZeros(expStr);
                if (expTrimmed.length() > 2) {
                    throw new IllegalArgumentException("Exponent out of [0, " + MAX_DEGREE + "]: " + truncateForError(expStr));
                }
                int exp = Integer.parseInt(expTrimmed);
                if (exp < 0 || exp > MAX_DEGREE) {
                    throw new IllegalArgumentException("Exponent out of [0, " + MAX_DEGREE + "]: " + exp);
                }
                result ^= (1 << exp);
                continue;
            }
            throw new IllegalArgumentException("Invalid polynomial term \"" + truncateForError(term) + "\" in \"" + truncateForError(input) + "\"");
        }
        return result;
    }

    private static void validateRawInput(String s, String label) {
        if (s == null) {
            throw new IllegalArgumentException(label + " cannot be null");
        }
        if (s.length() > MAX_INPUT_LENGTH) {
            throw new IllegalArgumentException(label + " exceeds max length (" + MAX_INPUT_LENGTH + " chars)");
        }
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c < 0x20 && !Character.isWhitespace(c)) {
                throw new IllegalArgumentException(label + " contains invalid control character");
            }
        }
    }

    private static String truncateForError(String s) {
        if (s == null) {
            return "null";
        }
        return s.length() <= 64 ? s : s.substring(0, 61) + "...";
    }

    private static boolean isPolyVar(String token) {
        return token.equalsIgnoreCase("x") || token.equals("\u03B1") || token.equals("\u0391");
    }

    private static boolean isAsciiDigit(char c) {
        return c >= '0' && c <= '9';
    }

    private static boolean isAllAsciiDigits(String s) {
        for (int i = 0; i < s.length(); i++) {
            if (!isAsciiDigit(s.charAt(i))) {
                return false;
            }
        }
        return !s.isEmpty();
    }

    private static boolean isAsciiHexDigit(char c) {
        return isAsciiDigit(c) || (c >= 'a' && c <= 'f') || (c >= 'A' && c <= 'F');
    }

    private static String stripLeadingZeros(String s) {
        int i = 0;
        int len = s.length();
        while (i < len - 1 && s.charAt(i) == '0') {
            i++;
        }
        return i == 0 ? s : s.substring(i);
    }

    public static int parseBinary(String bin) {
        validateRawInput(bin, "Binary string");
        if (bin.isEmpty()) {
            throw new IllegalArgumentException("Invalid binary string: empty");
        }
        for (int i = 0; i < bin.length(); i++) {
            char c = bin.charAt(i);
            if (c != '0' && c != '1') {
                throw new IllegalArgumentException("Invalid binary digit '" + c + "' in \"" + truncateForError(bin) + "\"");
            }
        }
        String trimmed = stripLeadingZeros(bin);
        if (trimmed.length() > MAX_DEGREE + 1) {
            throw new IllegalArgumentException("Binary value exceeds max degree " + MAX_DEGREE + ": " + truncateForError(bin));
        }
        int res = 0;
        for (int i = 0; i < trimmed.length(); i++) {
            res = (res << 1) | (trimmed.charAt(i) - '0');
        }
        return res;
    }

    public static int parseHex(String hex) {
        validateRawInput(hex, "Hex string");
        if (hex.isEmpty()) {
            throw new IllegalArgumentException("Invalid hex string: empty");
        }
        for (int i = 0; i < hex.length(); i++) {
            if (!isAsciiHexDigit(hex.charAt(i))) {
                throw new IllegalArgumentException("Invalid hex character '" + hex.charAt(i) + "' in \"" + truncateForError(hex) + "\"");
            }
        }
        String trimmed = stripLeadingZeros(hex);
        if (trimmed.length() > 8) {
            throw new IllegalArgumentException("Hex value exceeds max degree " + MAX_DEGREE + ": 0x" + truncateForError(hex));
        }
        long val = Long.parseLong(trimmed, 16);
        if (val > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("Hex value exceeds max degree " + MAX_DEGREE + ": 0x" + truncateForError(hex));
        }
        return (int) val;
    }

    public String formatPoly(int value) {
        return formatPoly(value, "x");
    }

    public String formatPoly(int value, String var) {
        validateElement(value);
        return formatPolyStatic(value, var);
    }

    public static String formatPolyStatic(int value) {
        return formatPolyStatic(value, "x");
    }

    public static String formatPolyStatic(int value, String var) {
        if (var == null || var.isBlank()) {
            throw new IllegalArgumentException("Variable symbol cannot be null or blank");
        }
        if (value == 0) {
            return "0";
        }
        if (value < 0) {
            return "invalid(" + value + ")";
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 30; i >= 0; i--) {
            if ((value & (1 << i)) != 0) {
                if (sb.length() > 0) {
                    sb.append(" + ");
                }
                if (i == 0) {
                    sb.append("1");
                } else if (i == 1) {
                    sb.append(var);
                } else {
                    sb.append(var).append("^").append(i);
                }
            }
        }
        return sb.toString();
    }

    public String formatBinary(int value) {
        validateElement(value);
        String raw = Integer.toBinaryString(value);
        if (raw.length() >= degree) {
            return raw;
        }
        return "0".repeat(degree - raw.length()) + raw;
    }

    public String formatHex(int value) {
        validateElement(value);
        int hexDigits = Math.max(1, (degree + 3) / 4);
        return String.format("0x%0" + hexDigits + "X", value);
    }

    @Override
    public String toString() {
        return "GF(2^" + degree + ") [P(x) = " + formatPolyStatic(poly) + "]";
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof GF2m other)) return false;
        return this.poly == other.poly;
    }

    @Override
    public int hashCode() {
        return Objects.hash(poly);
    }
}
