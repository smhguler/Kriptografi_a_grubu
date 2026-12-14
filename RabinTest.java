import java.math.BigInteger;
import java.util.ArrayList;
import java.util.List;

/**
 * GF(2) uzerinde Rabin indirgenemezlik testi.
 *
 * Polinomlar BigInteger icinde bit dizisi olarak tutulur:
 * i. bit, x^i teriminin katsayisidir.
 *   x^3 + x + 1  ->  0b1011  ->  11
 *
 * GF(2)'de toplama ve cikarma XOR'dur.
 */
public class RabinTest {

    // ---------- GF(2)[x] temel islemleri ----------

    /** Polinomun derecesi (sifir polinom icin -1). */
    static int deg(BigInteger a) {
        return a.bitLength() - 1;
    }

    /** a mod f */
    static BigInteger mod(BigInteger a, BigInteger f) {
        int df = deg(f);
        while (deg(a) >= df) {
            a = a.xor(f.shiftLeft(deg(a) - df));
        }
        return a;
    }

    /** (a * b) mod f, kaydir-ve-topla yontemiyle. */
    static BigInteger mulMod(BigInteger a, BigInteger b, BigInteger f) {
        a = mod(a, f);
        BigInteger result = BigInteger.ZERO;
        int df = deg(f);
        for (int i = 0; i <= deg(b); i++) {
            if (b.testBit(i)) {
                result = result.xor(a);
            }
            a = a.shiftLeft(1);           // a = a * x
            if (a.testBit(df)) {
                a = a.xor(f);             // derece df'ye ulastiysa indirge
            }
        }
        return result;
    }

    /** gcd(a, b), Oklid algoritmasi. */
    static BigInteger gcd(BigInteger a, BigInteger b) {
        while (b.signum() != 0) {
            BigInteger r = mod(a, b);
            a = b;
            b = r;
        }
        return a;
    }

    /** x^(2^k) mod f: x'ten baslayip k kez kare al. */
    static BigInteger xPow2k(int k, BigInteger f) {
        BigInteger r = mod(BigInteger.TWO, f);   // BigInteger.TWO = 0b10 = x
        for (int i = 0; i < k; i++) {
            r = mulMod(r, r, f);
        }
        return r;
    }

    /** n'nin farkli asal bolenleri. */
    static List<Integer> primeFactors(int n) {
        List<Integer> ps = new ArrayList<>();
        for (int p = 2; (long) p * p <= n; p++) {
            if (n % p == 0) {
                ps.add(p);
                while (n % p == 0) n /= p;
            }
        }
        if (n > 1) ps.add(n);
        return ps;
    }

    // ---------- Rabin testi ----------

    /**
     * f, GF(2) uzerinde n. dereceden bir polinom olsun. f indirgenemezdir
     * ancak ve ancak:
     *   1) n'nin her p asal boleni icin gcd(x^(2^(n/p)) - x, f) = 1
     *   2) x^(2^n) = x (mod f)
     */
    static boolean isIrreducible(BigInteger f) {
        int n = deg(f);
        if (n <= 0) return false;      // sabitler indirgenemez sayilmaz
        if (n == 1) return true;       // x ve x+1

        BigInteger x = BigInteger.TWO;

        for (int p : primeFactors(n)) {
            BigInteger h = xPow2k(n / p, f).xor(x);   // x^(2^(n/p)) - x
            if (!gcd(f, h).equals(BigInteger.ONE)) {
                return false;
            }
        }
        return xPow2k(n, f).equals(mod(x, f));
    }

    // ---------- Yardimci: okunabilir yazdirma ----------

    static String toPolyString(BigInteger a) {
        if (a.signum() == 0) return "0";
        StringBuilder sb = new StringBuilder();
        for (int i = deg(a); i >= 0; i--) {
            if (!a.testBit(i)) continue;
            if (sb.length() > 0) sb.append(" + ");
            if (i == 0) sb.append("1");
            else if (i == 1) sb.append("x");
            else sb.append("x^").append(i);
        }
        return sb.toString();
    }

    /** Us listesinden polinom kur: poly(8,4,3,1,0) = x^8+x^4+x^3+x+1 */
    static BigInteger poly(int... exps) {
        BigInteger r = BigInteger.ZERO;
        for (int e : exps) r = r.flipBit(e);
        return r;
    }

    public static void main(String[] args) {
        BigInteger[] tests = {
            poly(2, 1, 0),              // x^2+x+1            indirgenemez
            poly(3, 1, 0),              // x^3+x+1            indirgenemez
            poly(4, 2, 0),              // (x^2+x+1)^2        indirgenebilir
            poly(4, 1, 0),              // x^4+x+1            indirgenemez
            poly(5, 2, 0),              // x^5+x^2+1          indirgenemez
            poly(8, 4, 3, 1, 0),        // AES polinomu       indirgenemez
            poly(8, 4, 3, 2, 0),        // x^8+x^4+x^3+x^2+1  indirgenemez
            poly(8, 0),                 // x^8+1 = (x+1)^8    indirgenebilir
            poly(128, 7, 2, 1, 0),      // GCM polinomu       indirgenemez
        };

        for (BigInteger f : tests) {
            System.out.printf("%-30s -> %s%n", toPolyString(f),
                    isIrreducible(f) ? "indirgenemez" : "indirgenebilir");
        }
    }
}
