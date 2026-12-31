package dev.mangareader.parser

import org.jsoup.Jsoup
import org.junit.Assert.assertEquals
import org.junit.Test

class DoujinDesuPagesTest {
    private fun doc(html: String) = Jsoup.parse(html, "https://doujin.desu.xxx/")

    @Test fun list_readsEachCardOnce_ignoringLinksOutsideMain() {
        val items = DoujinDesuPages.list(doc("""<nav><a href="/manga/nav"><img alt="Nav" src="/n.webp"></a></nav><main>
            <a href="/manga/a-b"><img alt="A &amp; B" src="https://pic.desu.xxx/content/manga/a-b/1.webp"><img alt="flag" src="https://flagcdn.com/jp.png"></a>
            <a href="/manga/a-b"><h3>A &amp; B</h3></a></main>"""))
        assertEquals(listOf("/manga/a-b"), items.map { it.url })
        assertEquals("A & B", items[0].title)
        assertEquals("https://pic.desu.xxx/content/manga/a-b/1.webp", items[0].cover)
    }

    @Test fun details_chaptersOldestFirst_withoutReadNowButton() {
        val d = DoujinDesuPages.details(doc("""<head><meta property="og:image" content="https://pic.desu.xxx/content/manga/x/c.webp"></head><main><h1>X</h1>
            <a href="/reader/1"><span>READ NOW</span></a><a href="/authors/n-a">N/A</a><a href="/authors/kim">Kim</a><a href="/genres/drama">Drama</a>
            <div class="rich-text-content"><p>Text</p></div>
            <a href="/reader/2"><span>2</span><h3>X Chapter 2</h3></a><a href="/reader/1"><span>1</span><h3>X Chapter 1</h3></a></main>"""))
        assertEquals(listOf("/reader/1" to "X Chapter 1", "/reader/2" to "X Chapter 2"), d.chapters)
        assertEquals(setOf("Kim"), d.authors)
        assertEquals(setOf("Drama"), d.tags)
        assertEquals("Text", d.description)
        assertEquals("https://pic.desu.xxx/content/manga/x/c.webp", d.cover)
    }

    @Test fun pages_skipBanners_andKeepSignedUrls() {
        assertEquals(
            listOf("https://amz-ch.desu.pics/1%20%281%29.webp?a=1&b=2"),
            DoujinDesuPages.pages(doc("""<img alt="Page banner" src="https://ad/x.gif"><img alt="Page 1" src="https://amz-ch.desu.pics/1%20%281%29.webp?a=1&amp;b=2">""")),
        )
    }
}
