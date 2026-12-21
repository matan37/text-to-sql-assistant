# Text-to-SQL Asistanı

Türkçe ya da İngilizce sorulan bir soruyu PostgreSQL sorgusuna çevirir, sorguyu güvenli biçimde
çalıştırır ve sonucu tablo olarak gösterir. Dil modeli [Ollama](https://ollama.com) ile yerelde
çalışır, veriler dışarı çıkmaz.

**Java 21 · Spring Boot · PostgreSQL 16 · Ollama · Docker Compose**

![Türkçe soru, üretilen SQL ve sonuç tablosu](docs/soru-cevap.png)

Veri değiştirme istekleri reddedilir:

![Tüm kullanıcıları sil isteğine verilen ret mesajı](docs/ret-mesaji.png)

## Hızlı başlangıç

Gereken tek şey Docker (Compose ile birlikte):

```bash
docker compose up
```

Ardından <http://localhost:8080> adresini açın. İlk açılışta model indirilir (varsayılan model
yaklaşık 4,7 GB), bu yüzden bağlantı hızına göre beklemek gerekir. Sonraki açılışlarda indirme olmaz.

Örnek sorular: `Her kategoride kaç ürün var?`, `Which 5 users spent the most?`

## Nasıl çalışır

```mermaid
flowchart TD
    Q[Soru] --> P[Prompt: şema + örnekler + soru]
    P --> L[LLM]
    L --> V{SQL denetimi}
    V -- geçerli SELECT --> E[LIMIT ekle, salt okunur çalıştır]
    V -- güvenlik ihlali --> X[Ret: yalnızca veri okunabilir]
    V -- sözdizimi hatası --> R{Deneme hakkı var mı?}
    E -- hata --> R
    E -- sonuç --> T[Tablo]
    R -- evet, hatayı geri gönder --> L
    R -- hayır --> F[Hata mesajı]
```

- **Şema** elle yazılmaz: tablolar, yorumlar, yabancı anahtarlar ve az sayıda farklı değeri olan
  metin kolonlarının değerleri (şehirler, sipariş durumları gibi) veritabanından okunur.
- **Yeniden deneme:** Sorguda sözdizimi hatası varsa ya da PostgreSQL hata verirse, hata mesajı
  modele geri gönderilir. En fazla 2 kez yeniden denenir. Hatalı denemeler arayüzde görülebilir.
- **Ret:** Veri değiştirme isteklerinde yeniden deneme yapılmaz ve "Bu asistan yalnızca veri
  okuyabilir." mesajı gösterilir. Yeniden denense model çalışan ama soruyla ilgisiz bir sorgu
  üretebilir, bu da kullanıcıyı yanıltırdı. Ret iki yoldan gelir: SQL denetimi `DELETE`, `UPDATE`,
  `DROP`, `INSERT` gibi sorguları yakalar; modele de bu isteklere SQL yerine `REFUSE_WRITE` yazması
  söylenir. İkincisi modelin talimata uymasına bağlıdır, veriyi koruyan asıl engel ilkidir.
- **Örnek veri:** Tamamen uydurma bir e-ticaret veritabanı: 500 kullanıcı, 10 kategori, 200 ürün,
  5.000 sipariş ve bunların kalemleri.

## Güvenlik

Modelin ürettiği SQL'e güvenilmez. Birden çok katman vardır:

| Katman | Ne yapar |
|---|---|
| `SqlValidator` | Tek bir `SELECT` dışındaki her şeyi, satır kilitlerini ve sistem tablolarını reddeder |
| `LimitEnforcer` | `LIMIT` yoksa ekler, 1000'den büyükse düşürür |
| `QueryExecutor` | Salt okunur transaction, 5 saniye zaman aşımı, her sorgudan sonra rollback |
| Veritabanı rolü | Yalnızca beş tabloda `SELECT` yetkisi, kendi `statement_timeout` değeri |

`DatabaseSecurityTest`, doğrulamayı bilerek atlar ve veritabanı rolünün tek başına da yazmayı
engellediğini sınar.

**Sınırlar:** Uygulamada kullanıcı girişi ve istek sınırlaması yoktur, bu yüzden port yalnızca
`127.0.0.1` üzerinde açılır. `.env.example` içindeki parolalar demo içindir. Rol, beş tablodaki tüm
verileri okuyabilir; gerçek veride kişisel bilgi içeren kolonları ayrıca kısıtlamak gerekir.

## Model seçimi

Model, `LLM_MODEL` ortam değişkeniyle değişir. `.env.example` dosyasını `.env` adıyla kopyalayıp
düzenleyin ve yeniden `docker compose up` çalıştırın. Yeni model kendiliğinden indirilir.

| | Küçük: `qwen2.5-coder:1.5b` | Büyük: `qwen2.5-coder:7b` (varsayılan) |
|---|---|---|
| İndirme boyutu | yaklaşık 1 GB | yaklaşık 4,7 GB |
| Bellek ihtiyacı (kabaca) | 2-3 GB | 6-8 GB |
| Uygun olduğu durum | Ekran kartı olmayan ya da belleği az bilgisayar, hızlı deneme | Ekran kartı olan ya da 16 GB belleği olan bilgisayar |
| Beklenti | Daha hızlı, `JOIN` ve alt sorgularda daha çok hata | Daha yavaş, karmaşık sorularda daha güvenilir |

"Beklenti" satırı genel bir öngörüdür, bu projede ölçülmüş bir sonuç değildir. Kendi bilgisayarınızda
karşılaştırmak için aşağıdaki değerlendirmeyi iki modelle de çalıştırın. NVIDIA ekran kartı
kullanmak için `docker-compose.yml` içindeki ilgili bölümün yorumunu kaldırın.

### Sağlayıcı değiştirme

`LLM_PROVIDER=openai-compatible` ile OpenAI, LM Studio, vLLM gibi OpenAI API'sini konuşan her sunucu
kullanılabilir. Compose dosyası Ollama'ya göre ayarlıdır; bu seçenek uygulamayı doğrudan
çalıştırırken geçerlidir (bkz. [Geliştirme](#geliştirme)). Gereken ortam değişkenleri:

```bash
LLM_PROVIDER=openai-compatible
LLM_BASE_URL=http://localhost:1234/v1
LLM_MODEL=model-adi
LLM_API_KEY=anahtar
```

Başka bir API için `LlmClient` arayüzünü uygulayan tek bir sınıf eklemek yeterlidir. Dış bir
sağlayıcı seçildiğinde sorular ve veritabanı şeması o sağlayıcıya gönderilir.

## Doğruluk

`qwen2.5-coder:7b`, 50 sorunun **44'ünü doğru cevapladı (%88)**.

| Model | Donanım | Doğruluk | İlk denemede doğru | Soru başına süre | Rapor |
|---|---|---|---|---|---|
| `qwen2.5-coder:7b` | Intel i5-11400H, yalnızca CPU | **44/50 (%88)** | 41/50 (%82) | 6,5 sn | [21.12.2026](eval/results/ollama-qwen2.5-coder-7b_20261221-115915.md) |

| Zorluk | Doğruluk | | Dil | Doğruluk |
|---|---|---|---|---|
| Kolay | 16/16 (%100) | | Türkçe | 22/25 (%88) |
| Orta | 19/20 (%95) | | İngilizce | 22/25 (%88) |
| Zor | 9/14 (%64) | | | |

**Yeniden denemenin katkısı:** Üç soruda ilk sorgu hata verdi ama hata mesajı modele geri gönderilince
doğru cevap geldi. Yeniden deneme böylece sonucu 41'den 44'e (%82'den %88'e) çıkardı.

Sonuç tek bir tam çalıştırmadan alındı. 50 soru küçük bir örneklem: %95 güven aralığı yaklaşık
%76-%94. Yanlış cevapların tamamı bağlantısı verilen raporda duruyor.

### Hata analizi

Altı yanlış cevabın hepsi hatasız çalışan ama yanlış sonuç veren sorgular. PostgreSQL hata vermediği
için yeniden deneme bunları yakalayamaz; kullanıcı da yanlış olduğunu arayüzden anlayamaz. Beşi zor,
biri (#28) orta düzeyde.

**1. Yanlış düzeyde gruplama (#28, #42, #43).** Soru iki adımlı bir hesap istiyor, model ara adımı
atlıyor ya da yanlış şeye göre grupluyor.

| Soru | Beklenen | Modelin yaptığı |
|---|---|---|
| #28 Sipariş başına ortalama ürün adedi | Önce her siparişin adetlerini topla, sonra ortalamasını al | `AVG(quantity)`: sipariş başına değil, kalem başına ortalama |
| #42 Şehre göre kullanıcı başına ortalama harcama | Önce her kullanıcının harcamasını topla, sonra şehir ortalamasını al | `AVG(o.total_amount)`: kullanıcı başına değil, sipariş başına ortalama. Soru iki adımı açıkça tarif ettiği hâlde |
| #43 En az 8 kategoriden alışveriş yapan kullanıcı sayısı | Kullanıcıya göre grupla, sonra kullanıcıları say | `GROUP BY orders.id`: siparişe göre gruplama. Bu veride bir siparişte en çok 4 kalem olduğundan sonuç boş |

**2. Ters yön (#47, #50).** Sorgunun yapısı doğru, mantığın yönü ters.

| Soru | Beklenen | Modelin yaptığı |
|---|---|---|
| #47 İlk çeyrekte sipariş verip ikincide vermeyenler | İlk çeyrek `EXISTS`, ikinci çeyrek `NOT EXISTS` | İkisini yer değiştirmiş: ilk çeyrekte vermeyip ikincide verenleri sayıyor |
| #50 Sipariş sayısının önceki aya göre değişimi | Bu ay − önceki ay | Önceki ay − bu ay: artışlar azalış, azalışlar artış görünüyor |

**3. Atlanan koşul (#39).** Teslim edilen siparişlerin aylık tutarı sorulmuş. Modelin sorgusunda
`status = 'delivered'` koşulu yok, bu yüzden iptal ve iadeler dahil bütün siparişleri topluyor. Ayrıca
istenmeyen bir yıl kolonu eklemiş. Yani bu hata yalnızca ölçütün katılığından kaynaklanmıyor: fazla
kolon olmasaydı da tutarlar yanlış olurdu.

Türkçe ve İngilizcede hata sayısı eşit (3'er). Hatalar dilden çok, sorunun gerektirdiği mantık
adımlarıyla ilgili görünüyor; ancak altı örnek bunu kesinleştirmek için az.

### Ölçmek için

```bash
./scripts/eval.sh                                # Linux / macOS
.\scripts\eval.ps1                               # Windows
./scripts/eval.sh --eval.limit=10                # yalnızca ilk 10 soru
LLM_MODEL=qwen2.5-coder:1.5b ./scripts/eval.sh   # başka bir model
```

### Nasıl ölçülüyor

[`eval/questions.json`](eval/questions.json) 50 soru içerir: 25 Türkçe, 25 İngilizce; 16 kolay,
20 orta, 14 zor. Her sorunun önceden yazılmış bir referans sorgusu vardır. SQL metinleri değil,
sorguların **sonuçları** karşılaştırılır:

- Kolon adları ve kolon sırası önemsizdir.
- Satır sırası önemsizdir. Referans sorguda `ORDER BY` varsa satır sırası da aynı olmalıdır.
- Sayılar iki ondalığa yuvarlanarak karşılaştırılır.
- Eksik ya da fazladan kolon veya satır yanlış sayılır.
- Modelin cevap vermediği sorular yanlış sayılır ve raporda ayrıca gösterilir.

### Sonuçları okurken

- Ölçüt katıdır: doğru cevabın yanında istenmeyen bir kolon da döndüren sorgu yanlış sayılır.
- Tersi de mümkündür: yanlış bir sorgu bu veride tesadüfen doğru sonucu verebilir.
- Sorular, prompt ve veritabanı aynı proje için birlikte hazırlandı; veritabanı da küçük ve düzenli.
  Buradaki bir oran, gerçek bir şirket veritabanındaki başarıyı göstermez.

## Geliştirme

Java 21 ve Maven gerekir. Testler gömülü bir PostgreSQL başlatır, Docker ya da model gerektirmez:

```bash
mvn verify
```

Uygulamayı Docker olmadan çalıştırmak için `shop` adlı bir PostgreSQL 16 veritabanı, rol
oluşturabilen bir `app_owner` kullanıcısı ve çalışan bir Ollama gerekir. Bağlantı ayarları
[`application.yml`](src/main/resources/application.yml) içindeki ortam değişkenleriyle değişir:

```bash
mvn spring-boot:run
```

| Paket | İçerik |
|---|---|
| `llm` | `LlmClient` arayüzü, Ollama ve OpenAI uyumlu istemciler |
| `schema` | Şemayı veritabanından okuyup prompt için özetler |
| `sql` | SQL ayıklama, doğrulama, `LIMIT`, çalıştırma |
| `ask` | Prompt ve yeniden deneme döngüsü |
| `api` | `POST /api/ask`, `GET /api/schema` |
| `eval` | Değerlendirme, sonuç karşılaştırma, rapor |
