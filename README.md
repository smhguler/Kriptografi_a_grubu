# Kriptografi A grubu: GF(2^m) sonlu cismi

| Madde | Nerede |
|---|---|
| 1. Girilen indirgenemez polinom altında GF(2^m) elemanlarını üretme | `GF2mApp.generateElements`, arayüzde "Elemanlar" sekmesi |
| 2. İki elemanın çarpımı | `GF2mApp.multiply` (kaydır ve topla, mod f), "Çarpım" sekmesi |
| 3. Kullanıcının polinomu altında iki matrisin çarpımı | `GF2mApp.matrixMultiply` (toplama XOR), "Matris çarpımı" sekmesi |
| 4. Arayüz | `GF2mFX` (JavaFX), yedek olarak `GF2mApp` (Swing) |

m ve polinom ayrı girilir; polinomun derecesi m değilse ya da polinom indirgenebilirse cisim kurulmaz.
İndirgenemezlik Rabin testiyle kontrol edilir (`GF2mApp.isIrreducible`, adım adım gösterimi "İndirgenemezlik (Rabin)" sekmesinde).

Girdi biçimleri: polinom `x^3+x+1`, onaltılık `0xB`, ikilik `0b1011`, onluk `11`.
`1011` gibi önek olmadan yazılan sayı onluk okunur.

## Çalıştırma

`calistir.bat` dosyasına çift tıkla. JavaFX'i `PATH_TO_FX` ortam değişkeninden, yaygın SDK klasörlerinden
ya da Maven önbelleğinden bulur. Bulamazsa Swing sürümünü açar.

Konsol testi (JavaFX gerekmez):

```
javac -encoding UTF-8 -d out GF2mApp.java
java -cp out GF2mApp --test
```
