package com.mersad.gold.prices

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONObject
import java.math.BigDecimal
import java.math.RoundingMode
import java.net.HttpURLConnection
import java.net.URL
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.zip.GZIPInputStream

/**
 * الأسعار.
 *
 * المصدر الوحيد: ملف الأسعار الموحّد gold.json اللي مرصد بينشره
 * (elsayed-app-support.github.io/gold-data/gold.json).
 * التطبيق مابيقراش من «الذهب اليوم» ولا من جولد بيليون مباشرة — الملف نفسه
 * هو اللي بيدير السلسلة الاحتياطية، وبيقول price_source وconfirmed وسبب عدم التأكيد.
 *
 * لو التحميل فشل: بنعرض آخر نسخة ناجحة محفوظة على الجهاز، وموسومة إنها قديمة،
 * وبنفضل موسومين كده لحد ما تحميل جديد ينجح.
 */

/** بعد كام ساعة من غير تحديث نعتبر المصدر واقف. */
const val STALE_AFTER_HOURS = 12L

object Endpoints {
    /** الملف الموحّد — المصدر الوحيد اللي التطبيق بيقرا منه. */
    const val GOLD_JSON = "https://elsayed-app-support.github.io/gold-data/gold.json"

    /** روابط المستودع — مصدر واحد بدل ما تتكرر في الشاشات. */
    const val REPO_WEB = "https://github.com/elsayed-app-support/mersad-gold"
    const val RELEASES = REPO_WEB + "/releases"
    const val GITHUB_API_LATEST = "https://api.github.com/repos/elsayed-app-support/mersad-gold/releases/latest"
    // مفيش أي مسار تاني للأسعار: الملف الموحّد هو الوحيد.
    const val OUNCE_GRAMS = 31.1035
}

object Http {
    private const val UA = "Mozilla/5.0 (Linux; Android 13; mersad-gold/3.0.0) AppleWebKit/537.36 Chrome/120 Mobile Safari/537.36"

    /**
     * خطّاف للاختبارات فقط: لو متسجّل، بيرجّع الردّ بدل الشبكة الحقيقية.
     * الإنتاج بيسيبه null، فمفيش أي فرق في السلوك بره الاختبارات.
     */
    @Volatile
    var override: ((String) -> String)? = null

    fun get(url: String, timeoutMs: Int = 20000): String {
        override?.let { return it(url) }
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = timeoutMs
            readTimeout = timeoutMs
            setRequestProperty("User-Agent", UA)
            setRequestProperty("Accept", "application/json,text/html,*/*")
            setRequestProperty("Accept-Encoding", "gzip")
            instanceFollowRedirects = true
        }
        try {
            val code = conn.responseCode
            if (code !in 200..299) throw IllegalStateException("HTTP $code")
            val stream = conn.inputStream
            val body = if ("gzip".equals(conn.contentEncoding, true)) {
                GZIPInputStream(stream).bufferedReader(Charsets.UTF_8).use { it.readText() }
            } else {
                stream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            }
            return body
        } finally {
            conn.disconnect()
        }
    }
}

/** سعر منشور لمؤشر واحد. */
data class Quote(
    val key: String,
    val label: String,
    val sell: BigDecimal?,
    val buy: BigDecimal? = null,
    val updatedAt: String? = null,
    /** سعر عالمي بالدولار للأونصة (للمؤشر العالمي فقط). */
    val usdPerOunce: BigDecimal? = null,
    /**
     * true لما المصدر نفسه يقول إن الرقم ده تقدير محوّل مش سعر سوق.
     * القاعدة: الرقم ده مايتعرضش كسعر عيار.
     */
    val isEstimate: Boolean = false
)

/** سبيكة بسعر منشور من المصدر — مش محسوب. price_from = «سعر يبدأ من». */
data class PublishedBar(
    val key: String,
    val label: String,
    val karat: Int?,
    val priceFrom: java.math.BigDecimal?,
    val currency: String?,
    val readAt: String?,
    val source: String?,
    /** ملاحظة المنتج من الملف (bullion_products.note) — بتتعرض للمستخدم زي ما هي. */
    val note: String? = null,
    /** ملاحظة السعر (price_note): سعر منتج، مش سعر سوق عام. */
    val priceNote: String? = null
)

data class Snapshot(
    val gold: Map<String, Quote>,
    val silver: Map<String, Quote>,
    val updatedAt: String?,
    val fetchedAt: Long,
    /** goldjson = الملف الموحّد (المسار الوحيد دلوقتي). */
    val origin: String,
    /** price_source اللي الملف نفسه بيقوله: dahabalyoum أو bullion-live. */
    val priceSource: String? = null,
    /** confirmed=false معناها الأرقام مش مؤكدة من مصدرين، والسبب في unconfirmedReason. */
    val confirmed: Boolean = true,
    val unconfirmedReason: String? = null,
    /** وقت تحديث الفضة — مختلف عن وقت الذهب، وكل واحد بيتعرض بوقته. */
    val silverUpdatedAt: String? = null,
    /** الملف نفسه بيقول إن الفضة قديمة (silverStale). */
    val silverFlaggedStale: Boolean = false,
    val silverSource: String? = null,
    /** مين اللي أكّد الأرقام (confirmed_by) — جراماتي مثلًا. */
    val confirmedBy: String? = null,
    /** سبائك بأسعار منشورة من المصدر (bars). مفيش حساب هنا خالص. */
    val bars: Map<String, PublishedBar> = emptyMap(),
    /** سعر الجرام بالدولار لعيار ٢١ — منشور من المصدر (usdPerGram21). */
    val usdPerGram21: java.math.BigDecimal? = null,
    /** شرح المنتجات (سبائك BTC): سعر منتج مش سعر سوق عام. */
    val bullionNote: String? = null,
    val bullionPriceNote: String? = null
) {
    /** اسم المصدر اللي بيتعرض للمستخدم، مبني على البيانات مش على نص ثابت. */
    val sourceLabel: String
        get() = when (priceSource?.trim()?.lowercase()) {
            "bullion-live", "bullion_live", "bullionlive", "bullion" -> "جولد بيليون (Gold Bullion)"
            "dahabalyoum", "dahab" -> "الذهب اليوم — dahabalyoum.com"
            else -> "ملف الأسعار الموحّد"
        }

    /**
     * true لو المصدر نفسه مش محدّث. المصدر بيبعت وقت آخر تحديث، ولو ده قديم
     * يبقى الأرقام دي مش سعر اللحظة — ولازم تتقال كده للمستخدم مش تتقدم كأنها حالية.
     */
    val isStale: Boolean
        get() {
            val raw = updatedAt?.trim() ?: return true
            val instant = runCatching { java.time.OffsetDateTime.parse(raw).toInstant() }.getOrNull()
                ?: runCatching { java.time.Instant.parse(raw) }.getOrNull()
            if (instant != null) {
                val hours = Duration.between(instant, java.time.Instant.now()).toMinutes() / 60.0
                return hours >= STALE_AFTER_HOURS
            }
            val dt = runCatching {
                LocalDateTime.parse(raw, DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"))
            }.getOrNull() ?: runCatching {
                LocalDateTime.parse(raw, DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"))
            }.getOrNull() ?: return true
            return Duration.between(dt, LocalDateTime.now()).toHours() >= STALE_AFTER_HOURS
        }

    /**
     * وقت آخر تحديث بشكل مقروء (٢٠٢٦-١٢-٢٤ ١٥:٠١). الطابع الخام ISO بيتلخبط في العرض
     * من اليمين للشمال، فمش بنعرضه زي ما هو.
     */
    val updatedLabel: String
        get() {
            val raw = updatedAt?.trim() ?: return "غير مذكور"
            runCatching { java.time.OffsetDateTime.parse(raw) }.getOrNull()?.let {
                return it.format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"))
            }
            runCatching { java.time.Instant.parse(raw) }.getOrNull()?.let {
                return java.time.LocalDateTime.ofInstant(it, java.time.ZoneId.systemDefault())
                    .format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"))
            }
            return raw
        }

    /** true لو اللي بيتعرض مش المصدر الأساسي. */
    val isFallbackSource: Boolean
        get() = origin == "mersad" || when (priceSource?.trim()?.lowercase()) {
            "bullion-live", "bullion_live", "bullionlive" -> true
            else -> false
        }

    /**
     * الفضة قديمة لو الملف قال كده، أو لو وقتها أقدم من ١٢ ساعة.
     * بنستخدم وقت الفضة نفسه — مش وقت الذهب.
     */
    val silverIsStale: Boolean
        get() {
            if (silverFlaggedStale) return true
            val raw = silverUpdatedAt?.trim() ?: return true
            val instant = runCatching { java.time.OffsetDateTime.parse(raw).toInstant() }.getOrNull()
                ?: runCatching { java.time.Instant.parse(raw) }.getOrNull() ?: return true
            return Duration.between(instant, java.time.Instant.now()).toMinutes() >= STALE_AFTER_HOURS * 60
        }

    val silverUpdatedLabel: String
        get() {
            val raw = silverUpdatedAt?.trim() ?: return "غير مذكور"
            runCatching { java.time.OffsetDateTime.parse(raw) }.getOrNull()?.let {
                return it.format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"))
            }
            return raw
        }

    fun gold(key: String): BigDecimal? = gold[key]?.sell?.takeIf { gold[key]?.isEstimate != true }
    fun silver(key: String): BigDecimal? = silver[key]?.sell?.takeIf { silver[key]?.isEstimate != true }

    /** اسم الجهة اللي أكّدت الأرقام بالعربي — من غير ما نخترع مصدر مش موجود. */
    val confirmedByLabel: String?
        get() {
            val raw = confirmedBy?.trim()?.lowercase() ?: return null
            if (raw.isEmpty()) return null
            return when {
                raw.contains("gramaty") -> "جراماتي"
                raw.contains("bullion") -> "جولد بيليون"
                raw.contains("dahab") -> "الذهب اليوم"
                else -> confirmedBy
            }
        }

    /** سطر الإسناد اللي بيتعرض مع الأرقام نفسها. */
    val attributionLine: String
        get() = if (confirmed && confirmedByLabel != null) "تأكيد الأسعار: " + confirmedByLabel
        else "الأسعار غير مؤكدة من مصدر تاني"

    /**
     * سعر الجرام بالدولار — **منشور** من المصدر (usdPerGram21). مفيش حساب بديل:
     * لو المصدر مش ناشره، ده null والشاشة بتعرض «—».
     */
    val usdPerGram: BigDecimal?
        get() = usdPerGram21
}

data class Bar(val label: String, val weightGrams: BigDecimal?, val price: BigDecimal?)
data class Coin(val label: String, val weightGrams: BigDecimal?, val karat: Int?, val price: BigDecimal?)

data class PricesResult(
    val snapshot: Snapshot?,
    val bars: List<Bar>,
    val coins: List<Coin>,
    val error: String?,
    val fromCache: Boolean
)

/**
 * قارئ الملف الموحّد gold.json. ده المصدر الوحيد اللي التطبيق بيقرا منه —
 * مفيش قراءة مباشرة من «الذهب اليوم» ولا من جولد بيليون.
 *
 * الشكل: gold24/gold22/gold21/gold18/gold14/goldPound + details لكل عيار (sell/buy/confirmed)
 * + confirmed + unconfirmed_reason + price_source + updatedAt (ISO) + sources.
 */
object GoldJsonParser {

    /**
     * الفضة في gold.json على المستوى الأعلى: silver999 · silver925 · silverQuarterKilo · silverHalfKilo.
     * (كانت بتتقرا كخريطة فاضية، فشاشة الفضة والمحفظة كانت تقول «غير متاح» رغم إن الرقم في الملف.)
     */
    /** السبائك المنشورة: bars{ "10g": {price_from, karat, readAt, source, label} }. */
    private fun barsMap(root: JSONObject): Map<String, PublishedBar> {
        val obj = root.optJSONObject("bars") ?: return emptyMap()
        val bp = root.optJSONObject("bullion_products")
        val note = bp?.optString("note")?.takeIf { it.isNotBlank() }
        val priceNote = (bp?.optString("price_note") ?: root.optString("price_note")).takeIf { it.isNotBlank() }
        val out = LinkedHashMap<String, PublishedBar>()
        obj.keys().forEach { k ->
            val o = obj.optJSONObject(k) ?: return@forEach
            // الشكل الجديد: bars["10g"].price · القديم: price_from
            val raw = o.optString("price", "").trim().ifBlank { o.optString("price_from", "").trim() }
            val price = raw.toBigDecimalOrNull()
                ?: o.optDouble("price", o.optDouble("price_from", Double.NaN)).takeIf { !it.isNaN() }
                    ?.let { BigDecimal.valueOf(it) }
            out[k] = PublishedBar(
                key = k,
                label = o.optString("label").takeIf { it.isNotBlank() } ?: k,
                karat = o.optInt("karat", 0).takeIf { it > 0 },
                priceFrom = price,
                currency = o.optString("currency").takeIf { it.isNotBlank() },
                readAt = o.optString("readAt").takeIf { it.isNotBlank() },
                source = o.optString("source").takeIf { it.isNotBlank() },
                note = note,
                priceNote = priceNote
            )
        }
        return out
    }

    private fun silverMap(root: JSONObject): Map<String, Quote> {
        val out = LinkedHashMap<String, Quote>()
        fun put(key: String, label: String, jsonKey: String) {
            if (!root.has(jsonKey) || root.isNull(jsonKey)) return
            val v = root.optDouble(jsonKey, Double.NaN)
            if (v.isNaN()) return
            out[key] = Quote(key, label, BigDecimal.valueOf(v), null, null, null, false)
        }
        put("999", "فضة ٩٩٩", "silver999")
        put("925", "فضة ٩٢٥", "silver925")
        put("quarter", "ربع كيلو فضة", "silverQuarterKilo")
        put("half", "نصف كيلو فضة", "silverHalfKilo")
        return out
    }

    /** مين أكّد الأرقام: sources.confirmation.name أو details.*.confirmed_by. */
    private fun confirmedBy(root: JSONObject): String? {
        root.optJSONObject("sources")?.optJSONObject("confirmation")
            ?.optString("name")?.takeIf { it.isNotBlank() }?.let { return it }
        val details = root.optJSONObject("details")
        if (details != null) {
            for (k in details.keys()) {
                val v = details.optJSONObject(k)?.optString("confirmed_by")?.takeIf { it.isNotBlank() }
                if (v != null) return v
            }
        }
        return null
    }

    fun parse(body: String, fetchedAt: Long = System.currentTimeMillis()): Snapshot {
        val root = JSONObject(body)
        val gold = LinkedHashMap<String, Quote>()
        val details = root.optJSONObject("details")
        val poundObj = root.optJSONObject("pound")

        /** رقم منشور: بنقراه كنص عشان يفضل زي ما المصدر كتبه (من غير 6411.0). */
        fun num(o: JSONObject?, key: String): BigDecimal? {
            if (o == null || !o.has(key)) return null
            val raw = o.optString(key, "").trim()
            return raw.toBigDecimalOrNull()
                ?: o.optDouble(key).takeIf { !it.isNaN() }?.let { BigDecimal.valueOf(it) }
        }

        fun quote(key: String, label: String, sell: BigDecimal?, buy: BigDecimal?): Quote =
            Quote(key, label, sell, buy, root.optString("updatedAt").takeIf { it.isNotBlank() })

        // العيارات: الرقم من details["21"] لو موجود، وإلا من gold21
        listOf("24", "22", "21", "18", "14").forEach { k ->
            val d = details?.optJSONObject(k)
            val sell = num(d, "sell") ?: num(root, "gold$k")
            if (sell != null) gold[k] = quote(k, "عيار $k", sell, num(d, "buy"))
        }
        // الجنيه: كائن مستقل pound{sell,buy}
        val poundSell = num(poundObj, "sell") ?: num(root, "goldPound")
        if (poundSell != null) gold["pound"] = quote("pound", "جنيه ذهب", poundSell, num(poundObj, "buy"))
        // نصف وربع الجنيه: أرقام منشورة (goldHalfPound · goldQuarterPound) — مفيش حساب من الجنيه.
        num(root, "goldHalfPound")?.let { gold["half"] = quote("half", "نصف جنيه", it, null) }
        num(root, "goldQuarterPound")?.let { gold["quarter"] = quote("quarter", "ربع جنيه", it, null) }

        if (gold.isEmpty()) throw IllegalStateException("الملف مفيهوش أي سعر")

        val ounce = root.optString("ounceUsd", "").trim().toBigDecimalOrNull()
        if (ounce != null) {
            // أونصة بالدولار: عالمي صريح، مش سعر مصر
            gold["ounce"] = Quote("ounce", "الأونصة (دولار)", null, null,
                root.optString("updatedAt").takeIf { it.isNotBlank() }, ounce)
        }

        return Snapshot(
            gold = gold,
            silver = silverMap(root),
            updatedAt = root.optString("updatedAt").takeIf { it.isNotBlank() },
            fetchedAt = fetchedAt,
            origin = "goldjson",
            priceSource = root.optString("price_source").takeIf { it.isNotBlank() },
            confirmed = root.optBoolean("confirmed", true),
            unconfirmedReason = root.optString("unconfirmed_reason").takeIf { it.isNotBlank() },
            silverUpdatedAt = root.optString("silverUpdatedAt").takeIf { it.isNotBlank() },
            silverFlaggedStale = root.optBoolean("silverStale", false),
            silverSource = root.optString("silverSource").takeIf { it.isNotBlank() },
            confirmedBy = confirmedBy(root),
            bars = barsMap(root),
            usdPerGram21 = num(root, "usdPerGram21"),
            bullionNote = root.optJSONObject("bullion_products")?.optString("note")?.takeIf { it.isNotBlank() },
            bullionPriceNote = (root.optJSONObject("bullion_products")?.optString("price_note")
                ?: root.optString("price_note")).takeIf { it.isNotBlank() }
        )
    }
}

/** تخزين محلي: آخر لقطة + سجل يومي + محفظة. مفيش أي رفع لأي بيانات. */
class PriceStore(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("mersad_prices_v1", Context.MODE_PRIVATE)

    private val dateFmt: DateTimeFormatter = DateTimeFormatter.ISO_LOCAL_DATE

    fun save(s: Snapshot) {
        val o = JSONObject()
        o.put("origin", s.origin)
        o.put("priceSource", s.priceSource ?: "")
        o.put("confirmed", s.confirmed)
        o.put("unconfirmedReason", s.unconfirmedReason ?: "")
        o.put("silverUpdatedAt", s.silverUpdatedAt ?: "")
        o.put("silverStale", s.silverFlaggedStale)
        o.put("silverSource", s.silverSource ?: "")
        o.put("confirmedBy", s.confirmedBy ?: "")
        o.put("updatedAt", s.updatedAt ?: "")
        o.put("fetchedAt", s.fetchedAt)
        val g = JSONObject()
        s.gold.forEach { (k, q) ->
            g.put(k, JSONObject().apply {
                put("sell", q.sell?.toPlainString() ?: "")
                put("buy", q.buy?.toPlainString() ?: "")
                put("usdOz", q.usdPerOunce?.toPlainString() ?: "")
                put("label", q.label)
                put("estimate", q.isEstimate)
            })
        }
        val si = JSONObject()
        s.silver.forEach { (k, q) ->
            si.put(k, JSONObject().apply {
                put("sell", q.sell?.toPlainString() ?: "")
                put("buy", q.buy?.toPlainString() ?: "")
                put("label", q.label)
                put("estimate", q.isEstimate)
            })
        }
        o.put("gold", g)
        o.put("silver", si)
        val b = JSONObject()
        s.bars.forEach { (k, bar) ->
            b.put(k, JSONObject().apply {
                put("price_from", bar.priceFrom?.toPlainString() ?: "")
                put("label", bar.label)
                put("karat", bar.karat ?: 0)
                put("currency", bar.currency ?: "")
                put("readAt", bar.readAt ?: "")
                put("source", bar.source ?: "")
                put("note", bar.note ?: "")
                put("priceNote", bar.priceNote ?: "")
            })
        }
        o.put("bars", b)
        o.put("usdPerGram21", s.usdPerGram21?.toPlainString() ?: "")
        o.put("bullionNote", s.bullionNote ?: "")
        o.put("bullionPriceNote", s.bullionPriceNote ?: "")
        prefs.edit().putString("snap", o.toString()).putLong("last_fetch", s.fetchedAt).apply()
        recordDaily(s)
    }

    fun load(): Snapshot? {
        val raw = prefs.getString("snap", null) ?: return null
        return runCatching {
            val o = JSONObject(raw)
            val gold = LinkedHashMap<String, Quote>()
            val g = o.optJSONObject("gold") ?: JSONObject()
            for (k in g.keys()) {
                val q = g.getJSONObject(k)
                gold[k] = Quote(
                    k, q.optString("label", k),
                    q.optString("sell").toBigDecimalOrNull(),
                    null, null,
                    q.optString("usdOz").toBigDecimalOrNull(),
                    q.optBoolean("estimate", false)
                )
            }
            val silver = LinkedHashMap<String, Quote>()
            val si = o.optJSONObject("silver") ?: JSONObject()
            for (k in si.keys()) {
                val q = si.getJSONObject(k)
                silver[k] = Quote(k, q.optString("label", k), q.optString("sell").toBigDecimalOrNull(),
                    null, null, null, q.optBoolean("estimate", false))
            }
            val bars = LinkedHashMap<String, PublishedBar>()
            val bo = o.optJSONObject("bars") ?: JSONObject()
            for (k in bo.keys()) {
                val q = bo.getJSONObject(k)
                bars[k] = PublishedBar(
                    key = k,
                    label = q.optString("label", k),
                    karat = q.optInt("karat", 0).takeIf { it > 0 },
                    priceFrom = q.optString("price_from").toBigDecimalOrNull(),
                    currency = q.optString("currency").takeIf { it.isNotBlank() },
                    readAt = q.optString("readAt").takeIf { it.isNotBlank() },
                    source = q.optString("source").takeIf { it.isNotBlank() },
                    note = q.optString("note").takeIf { it.isNotBlank() },
                    priceNote = q.optString("priceNote").takeIf { it.isNotBlank() }
                )
            }
            Snapshot(
                gold, silver, o.optString("updatedAt").takeIf { it.isNotBlank() },
                o.optLong("fetchedAt"), o.optString("origin", "daha"),
                o.optString("priceSource").takeIf { it.isNotBlank() },
                // A3: علامة «غير مؤكد» وسببها لازم يفضلوا بعد إعادة تشغيل التطبيق.
                o.optBoolean("confirmed", true),
                o.optString("unconfirmedReason").takeIf { it.isNotBlank() },
                o.optString("silverUpdatedAt").takeIf { it.isNotBlank() },
                o.optBoolean("silverStale", false),
                o.optString("silverSource").takeIf { it.isNotBlank() },
                o.optString("confirmedBy").takeIf { it.isNotBlank() },
                bars = bars,
                usdPerGram21 = o.optString("usdPerGram21").toBigDecimalOrNull(),
                bullionNote = o.optString("bullionNote").takeIf { it.isNotBlank() },
                bullionPriceNote = o.optString("bullionPriceNote").takeIf { it.isNotBlank() }
            )
        }.getOrNull()
    }

    private fun recordDaily(s: Snapshot) {
        val day = LocalDate.now().format(dateFmt)
        val p21 = s.gold("21") ?: return
        val v = buildString {
            append("21=").append(p21.toPlainString())
            s.gold("24")?.let { append(";24=").append(it.toPlainString()) }
            s.gold("18")?.let { append(";18=").append(it.toPlainString()) }
            s.usdPerGram?.let { append(";usd_g=").append(it.toPlainString()) }
            append(";origin=").append(s.origin)
        }
        prefs.edit().putString("hist_$day", v).apply()
    }

    data class DayPoint(val date: LocalDate, val p21: BigDecimal?, val p24: BigDecimal?, val p18: BigDecimal?, val usdPerGram: BigDecimal?)

    fun history(): List<DayPoint> {
        val out = ArrayList<DayPoint>()
        prefs.all.forEach { (k, value) ->
            if (!k.startsWith("hist_")) return@forEach
            val date = runCatching { LocalDate.parse(k.removePrefix("hist_"), dateFmt) }.getOrNull() ?: return@forEach
            val map = (value as? String)?.split(";")?.mapNotNull {
                val parts = it.split("=")
                if (parts.size == 2) parts[0] to parts[1] else null
            }?.toMap() ?: return@forEach
            out += DayPoint(
                date,
                map["21"]?.toBigDecimalOrNull(),
                map["24"]?.toBigDecimalOrNull(),
                map["18"]?.toBigDecimalOrNull(),
                map["usd_g"]?.toBigDecimalOrNull()
            )
        }
        return out.sortedBy { it.date }
    }

    data class MonthRow(val month: YearMonth, val avg: BigDecimal?, val last: BigDecimal?, val changePct: BigDecimal?, val min: BigDecimal?, val max: BigDecimal?, val days: Int)

    fun monthly(points: List<DayPoint>, pick: (DayPoint) -> BigDecimal?): List<MonthRow> {
        val byMonth = points.filter { pick(it) != null }.groupBy { YearMonth.from(it.date) }
        return byMonth.map { (month, list) ->
            val values = list.mapNotNull(pick)
            val avg = values.reduce { a, b -> a + b }.divide(BigDecimal(values.size), 2, RoundingMode.HALF_UP)
            val last = pick(list.last())
            val first = values.first()
            val change = if (first.signum() == 0) null
            else last?.subtract(first)?.multiply(BigDecimal(100))?.divide(first, 2, RoundingMode.HALF_UP)
            MonthRow(month, avg, last, change, values.minOrNull(), values.maxOrNull(), list.size)
        }.sortedByDescending { it.month }
    }

    /** محفظة: أصول محفوظة على الجهاز فقط. */
    fun wallet(): List<WalletAsset> {
        val raw = prefs.getString("wallet", null) ?: return emptyList()
        return runCatching {
            val arr = org.json.JSONArray(raw)
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                WalletAsset(
                    id = o.optLong("id"),
                    kind = o.optString("kind", "gold"),
                    karat = o.optInt("karat", 21),
                    grams = o.optString("grams").toBigDecimalOrNull() ?: BigDecimal.ZERO,
                    cost = o.optString("cost").toBigDecimalOrNull()
                )
            }
        }.getOrDefault(emptyList())
    }

    fun saveWallet(list: List<WalletAsset>) {
        val arr = org.json.JSONArray()
        list.forEach { a ->
            arr.put(JSONObject().apply {
                put("id", a.id)
                put("kind", a.kind)
                put("karat", a.karat)
                put("grams", a.grams.toPlainString())
                put("cost", a.cost?.toPlainString() ?: "")
            })
        }
        prefs.edit().putString("wallet", arr.toString()).apply()
    }

    fun lastFetch(): Long = prefs.getLong("last_fetch", 0L)
    fun putString(key: String, value: String) = prefs.edit().putString(key, value).apply()
    fun getString(key: String): String? = prefs.getString(key, null)
}

data class WalletAsset(
    val id: Long,
    val kind: String,          // gold | silver
    val karat: Int,            // للذهب فقط
    val grams: BigDecimal,
    val cost: BigDecimal?      // إجمالي تكلفة الشراء
)

class PricesRepository(private val context: Context) {

    private val store = PriceStore(context)

    /**
     * المصدر الوحيد: gold.json الموحّد. مفيش قراءة مباشرة من «الذهب اليوم»
     * ولا من جولد بيليون — الملف نفسه هو اللي بيدير السلسلة الاحتياطية
     * وبيقول price_source و confirmed وسبب عدم التأكيد.
     *
     * لو التحميل فشل: بنعرض آخر نسخة ناجحة محفوظة، موسومة إنها قديمة.
     */
    fun load(): PricesResult {
        var error: String? = null
        runCatching {
            val body = Http.get(Endpoints.GOLD_JSON)
            val snap = GoldJsonParser.parse(body)
            store.save(snap)
            return PricesResult(snap, emptyList(), emptyList(), null, fromCache = false)
        }.onFailure { error = it.message ?: "تعذّر تحميل الأسعار" }

        val cached = store.load()
        if (cached != null) {
            return PricesResult(cached, emptyList(), emptyList(),
                "تعذّر تحديث الأسعار (" + (error ?: "المصدر مش رادّ") + "). دي آخر نسخة محفوظة، مش سعر اللحظة.",
                fromCache = true)
        }
        return PricesResult(null, emptyList(), emptyList(), error ?: "الأسعار مش متاحة دلوقتي", fromCache = false)
    }

    fun cached(): Snapshot? = store.load()
    fun store(): PriceStore = store
}
