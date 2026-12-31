package dev.mangareader.parser

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.koitharu.kotatsu.parsers.MangaLoaderContext
import org.koitharu.kotatsu.parsers.config.ConfigKey
import org.koitharu.kotatsu.parsers.core.PagedMangaParser
import org.koitharu.kotatsu.parsers.model.ContentType
import org.koitharu.kotatsu.parsers.model.Manga
import org.koitharu.kotatsu.parsers.model.MangaChapter
import org.koitharu.kotatsu.parsers.model.MangaListFilter
import org.koitharu.kotatsu.parsers.model.MangaListFilterCapabilities
import org.koitharu.kotatsu.parsers.model.MangaListFilterOptions
import org.koitharu.kotatsu.parsers.model.MangaPage
import org.koitharu.kotatsu.parsers.model.MangaParserSource
import org.koitharu.kotatsu.parsers.model.MangaState
import org.koitharu.kotatsu.parsers.model.MangaTag
import org.koitharu.kotatsu.parsers.model.RATING_UNKNOWN
import org.koitharu.kotatsu.parsers.model.SortOrder
import org.koitharu.kotatsu.parsers.util.LinkResolver
import org.koitharu.kotatsu.parsers.util.generateUid
import java.util.EnumSet
import java.util.Locale

/**
 * Replaces the library's DOUJINDESU parser: the site became a client-rendered app, so its HTML is an empty shell.
 * Its API only serves the site's own client, so pages are rendered in the off-screen WebView and read from the DOM.
 */
class DoujinDesuParser(context: MangaLoaderContext) : PagedMangaParser(context, MangaParserSource.DOUJINDESU, pageSize = 24) {

    override val configKeyDomain = ConfigKey.Domain("doujin.desu.xxx")
    override val availableSortOrders: Set<SortOrder> = SORTS.keys
    override val filterCapabilities = MangaListFilterCapabilities(isMultipleTagsSupported = true, isSearchSupported = true, isSearchWithFiltersSupported = true)

    override suspend fun getFilterOptions() = MangaListFilterOptions(availableTags = GENRES.mapTo(LinkedHashSet(), ::tag), availableContentTypes = TYPES, availableStates = STATES.keys)

    override suspend fun getListPage(page: Int, order: SortOrder, filter: MangaListFilter): List<Manga> {
        return render(listUrl(domain, page, order, filter), DoujinDesuPages.LIST_READY) { doc ->
            DoujinDesuPages.list(doc).map { seed(it.url, it.title, it.cover) }
        }
    }

    override suspend fun getDetails(manga: Manga): Manga =
        render("https://$domain${manga.url.trimEnd('/')}", DoujinDesuPages.DETAILS_READY) { doc ->
            val d = DoujinDesuPages.details(doc)
            manga.copy(
                title = d.title.ifEmpty { manga.title },
                coverUrl = d.cover ?: manga.coverUrl,
                description = d.description ?: manga.description,
                authors = d.authors.ifEmpty { manga.authors },
                tags = d.tags.mapTo(LinkedHashSet(), ::tag),
                chapters = d.chapters.map { (url, name) ->
                    MangaChapter(generateUid(url), name, 0f, 0, url, null, 0L, null, source)
                },
            )
        }

    override suspend fun getPages(chapter: MangaChapter): List<MangaPage> =
        render("https://$domain${chapter.url}", DoujinDesuPages.READER_READY) { doc ->
            DoujinDesuPages.pages(doc).map { MangaPage(generateUid(it), it, null, source) }
        }

    /** The library default runs one search per title word, i.e. one WebView each. */
    override suspend fun getRelatedManga(seed: Manga): List<Manga> = emptyList()

    override suspend fun resolveLink(resolver: LinkResolver, link: HttpUrl): Manga? {
        val slug = link.pathSegments.takeIf { it[0] == "manga" }?.getOrNull(1)?.takeIf { it.isNotEmpty() } ?: return null
        return getDetails(seed("/manga/$slug", slug, null))
    }

    private fun seed(url: String, title: String, cover: String?) = Manga(
        id = generateUid(url),
        title = title,
        altTitles = emptySet(),
        url = url,
        publicUrl = "https://$domain$url",
        rating = RATING_UNKNOWN,
        contentRating = sourceContentRating,
        coverUrl = cover,
        tags = emptySet(),
        state = null,
        authors = emptySet(),
        source = source,
    )

    private suspend fun <T> render(url: String, readyJs: String, parse: (Document) -> T): T {
        val html = (context as KotatsuContext).renderPage(url, readyJs) ?: context.requestBrowserAction(this, url)
        return withContext(Dispatchers.Default) { parse(Jsoup.parse(html, url)) }
    }

    companion object {
        /** The site's `type` values are these names in lower case; it takes one at a time. */
        val TYPES: Set<ContentType> = EnumSet.of(ContentType.MANGA, ContentType.MANHWA, ContentType.DOUJINSHI)

        /** To the site's `status` and `sort` values; the first sort is the site's default. */
        val STATES = mapOf(MangaState.ONGOING to "publishing", MangaState.FINISHED to "completed", MangaState.PAUSED to "hiatus")
        val SORTS = linkedMapOf(
            SortOrder.NEWEST to "newest",
            SortOrder.UPDATED to "latest_chapter",
            SortOrder.NEWEST_ASC to "oldest",
            SortOrder.RATING to "rating",
            SortOrder.ALPHABETICAL to "title_asc",
        )

        /** The site's genres, without its misspelt duplicates and without the ones that sexualise minors: keep those out. */
        val GENRES: List<String> = (
                "Ahegao|All The Way Through|Amputee|Anal|Anorexia|Apron|Artist CG|Aunt|Bald|Bestiality|Big Ass|Big Breast|" +
                "Big Penis|Bike Shorts|Bikini|Birth|Bisexual|Blackmail|Blindfold|Bloomers|Blowjob|Body Swap|Bodysuit|" +
                "Bondage|Business Suit|Cheating|Collar|Condom|Cousin|Crossdressing|Cunnilingus|DILF|Dark Skin|Daughter|" +
                "Defloration|Demon|Demon Girl|Dick Growth|Double Penetration|Drugs|Drunk|Elf|Emotionless Sex|Exhibitionism|" +
                "Eyepatch|Females Only|Femdom|Filming|Fingering|Foot|Footjob|Full Color|Furry|Futanari|Garter Belt|" +
                "Gender Bender|Ghost|Glasses|Group|Guro|Gyaru|Hairy|Handjob|Harem|Horns|Huge Breast|Huge Penis|Humiliation|" +
                "Impregnation|Incest|Inflation|Insect|Inseki|Inverted Nipples|Invisible|Kemomimi|Kimono|Lactation|Leotard|" +
                "Lingerie|MILF|Maid|Males Only|Masturbation|Miko|Mind Break|Mind Control|Minigirl|Miniguy|Monster|" +
                "Monster Girl|Mother|Multi-work Series|Muscle|Nakadashi|Necrophilia|Netorare|Niece|Nipple Fuck|Nurse|" +
                "Old Man|Oyakodon|Paizuri|Pantyhose|Possession|Pregnant|Prostitution|Rape|Rimjob|Scat|Sex Toys|Shemale|" +
                "Sister|Sleeping|Slime|Small Breast|Snuff|Sole Female|Sole Male|Stocking|Story Arc|Sumata|Sweating|" +
                "Swimsuit|Tanlines|Teacher|Tentacles|Tomboy|Tomgirl|Torture|Twins|Twintails|Uncensored|Unusual Pupils|" +
                "Virginity|Webtoon|Widow|X-Ray|Yandere|Yaoi|Yuri"
            ).split('|')

        fun tag(genre: String) = MangaTag(genre, genre.lowercase(Locale.ROOT).replace(' ', '-'), MangaParserSource.DOUJINDESU)

        /** With several genres the site lists titles that have any of them. */
        fun listUrl(domain: String, page: Int, order: SortOrder, filter: MangaListFilter): String {
            val url = "https://$domain/explore".toHttpUrl().newBuilder().addQueryParameter("page", page.toString())
            filter.query?.let { url.addQueryParameter("search", it) }
            if (filter.tags.isNotEmpty()) url.addQueryParameter("genre", filter.tags.joinToString(",") { it.key })
            filter.types.firstOrNull()?.let { url.addQueryParameter("type", it.name.lowercase(Locale.ROOT)) }
            filter.states.firstOrNull()?.let { url.addQueryParameter("status", STATES.getValue(it)) }
            return url.addQueryParameter("sort", SORTS.getValue(order)).build().toString()
        }
    }
}

/** Pure reading of the rendered pages, plus the JS conditions telling that each one has its content. */
internal object DoujinDesuPages {
    const val LIST_READY = "!!document.querySelector('main a[href^=\"/manga/\"] img') || " +
        "/No results found/.test((document.querySelector('main') || {}).textContent)"
    const val DETAILS_READY = "!!document.querySelector('main h1') && (!!document.querySelector('main a[href^=\"/reader/\"] h3') || " +
        "/List Chapter \\(0\\)/.test(document.querySelector('main').textContent))"
    const val READER_READY = "(function(p){return p.length > 0 && p.every(function(i){return /^https?:/.test(i.getAttribute('src'))})})" +
        "([].slice.call(document.querySelectorAll('img[alt^=\"Page \"]')))"

    class Item(val url: String, val title: String, val cover: String?)
    class Details(
        val title: String, val cover: String?, val description: String?,
        val authors: Set<String>, val tags: Set<String>, val chapters: List<Pair<String, String>>,
    )

    /** Each card links its title twice: around the cover and around the name. */
    fun list(doc: Document): List<Item> = doc.select("main a[href^=/manga/]:has(img)").mapNotNull { a ->
        val img = a.selectFirst("img[src*=/content/manga/]") ?: a.selectFirst("img")!!
        img.attr("alt").takeIf { it.isNotBlank() }?.let { Item(a.attr("href"), it, img.absUrl("src").ifEmpty { null }) }
    }.distinctBy { it.url }

    /** Chapters come newest first on the site; returned oldest first, as Kotatsu parsers do. */
    fun details(doc: Document): Details {
        val main = doc.selectFirst("main") ?: doc.body()
        return Details(
            title = main.selectFirst("h1")?.text().orEmpty(),
            cover = doc.selectFirst("meta[property=og:image]")?.attr("content")?.takeIf { "/content/manga/" in it },
            description = main.selectFirst(".rich-text-content")?.text()?.ifEmpty { null },
            authors = main.names("/authors/"),
            tags = main.names("/genres/"),
            chapters = main.select("a[href^=/reader/]:has(h3)").map { it.attr("href") to it.selectFirst("h3")!!.text() }
                .distinctBy { it.first }.asReversed(),
        )
    }

    fun pages(doc: Document): List<String> = doc.select("img[alt~=^Page \\d+$]").map { it.absUrl("src") }.filter { it.isNotEmpty() }

    private fun org.jsoup.nodes.Element.names(prefix: String) =
        select("a[href^=$prefix]").map { it.text() }.filterTo(LinkedHashSet()) { it.isNotBlank() && it != "N/A" }
}
