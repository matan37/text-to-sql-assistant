# Text-to-SQL Asistanı

Türkçe ya da İngilizce sorulan bir soruyu PostgreSQL sorgusuna çevirir, sorguyu güvenli biçimde
çalıştırır ve sonucu tablo olarak gösterir. Dil modeli [Ollama](https://ollama.com) ile yerelde
çalışır, veriler dışarı çıkmaz.

**Java 21 · Spring Boot · PostgreSQL 16 · Ollama · Docker Compose**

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

> **Henüz ölçülmedi.** Değerlendirme aracı hazır ve testleri geçiyor, ancak 50 soru gerçek bir
> modelle henüz çalıştırılmadı. Bu yüzden burada bir oran verilmiyor.

| Model | Donanım | Doğruluk | İlk denemede doğru | Soru başına süre | Rapor |
|---|---|---|---|---|---|
| `qwen2.5-coder:1.5b` | - | ölçülmedi | ölçülmedi | ölçülmedi | - |
| `qwen2.5-coder:7b` | - | ölçülmedi | ölçülmedi | ölçülmedi | - |

Tablo doldurulurken: sonuçlar tek bir tam çalıştırmadan (50 soru) alınır, en iyi çalıştırma seçilmez
ve yanlış cevapları da içeren rapor `eval/results` altında depoya eklenir.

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
