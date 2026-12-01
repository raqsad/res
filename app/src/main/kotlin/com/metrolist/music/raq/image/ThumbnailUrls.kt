package com.metrolist.music.raq.image

/**
 * Thumbnail YouTube Music (lh3.googleusercontent.com, yt3.ggpht.com, ...) membawa parameter ukuran di
 * ujung URL, misalnya `=w60-h60-l90-rj` atau `=w226-h226`. Fungsi ini mengganti parameter itu supaya
 * server mengirim gambar dengan ukuran yang diminta. URL lain (bukan googleusercontent/ggpht) tidak diubah.
 */
private val SizeParam = Regex("=(?:w\\d+-h\\d+|s\\d+)[^/?&#=]*$")
private val SizedHosts = listOf("googleusercontent.com", "ggpht.com")

fun String.withThumbnailSize(px: Int): String {
    if (SizedHosts.none { contains(it) }) return this
    val size = px.coerceIn(60, 1200)
    val param = "=w$size-h$size-l90-rj"
    return if (SizeParam.containsMatchIn(this)) replace(SizeParam, param) else this + param
}

/** Ukuran standar supaya URL yang diminta tidak terlalu beragam (cache lebih sering kena). */
private val Buckets = intArrayOf(120, 226, 400, 544, 800, 1200)

/** Bulatkan kebutuhan piksel ke atas ke ukuran standar terdekat, lalu batasi dengan [maxPx]. */
fun thumbnailBucket(neededPx: Int, maxPx: Int): Int =
    (Buckets.firstOrNull { it >= neededPx } ?: Buckets.last()).coerceAtMost(maxPx)
