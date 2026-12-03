package lab.proof

import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import lab.fixed.FileEntry
import lab.fixed.FileImport
import lab.fixed.ImportProgress
import lab.fixed.ImportStatus
import lab.fixed.Page
import lab.fixed.PageClient
import lab.fixed.files
import lab.fixed.matchingFiles
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class FileImportTest {

    @Test
    fun loadPageReturnsOnlyRequestedPage() = runBlocking {
        val client = PageClient()
        val page = client.loadPage(2)
        assertEquals(
            listOf(FileEntry("src/Parser.kt", 7), FileEntry("logo.svg", 40), FileEntry("src/Report.kt", 5)),
            page.entries,
        )
        assertEquals(3, page.next)
        assertEquals(listOf(2), client.requestedPages)
    }

    @Test
    fun coldFlowLoadsNothingUntilCollectedAndRestartsFromFirstPage() = runBlocking {
        val client = PageClient()
        val flow = client.matchingFiles("kt", 3)
        assertEquals(emptyList<Int>(), client.requestedPages, "создание потока ничего не загружает")

        val first = flow.toList()
        val second = flow.toList()
        assertEquals(first, second)
        assertEquals(listOf(1, 2, 1, 2), client.requestedPages, "каждый сбор начинается с первой страницы")
    }

    @Test
    fun filesFlowEmitsEntriesInTableOrder() = runBlocking {
        val client = PageClient()
        val paths = client.files().toList().map { it.path }
        assertEquals(
            listOf("README.md", "src/Main.kt", "src/Parser.kt", "logo.svg", "src/Report.kt", "src/Cache.kt", "notes.txt"),
            paths,
        )
        assertEquals(listOf(1, 2, 3), client.requestedPages)
    }

    @Test
    fun ktLimit3StopsAfterSecondPage() = runBlocking {
        val client = PageClient()
        val result = FileImport(client, "kt", 3).run()
        assertEquals(ImportProgress(ImportStatus.DONE, 3, 24), result)
        assertEquals(listOf(1, 2), client.requestedPages, "третью страницу запрашивать нельзя")
    }

    @Test
    fun javaReadsAllPagesAndFindsNothing() = runBlocking {
        val client = PageClient()
        val result = FileImport(client, "java", 3).run()
        assertEquals(ImportProgress(ImportStatus.DONE, 0, 0), result)
        assertEquals(listOf(1, 2, 3), client.requestedPages)
    }

    @Test
    fun askedForThreeFoundTwo() = runBlocking {
        val pages = mapOf(
            1 to Page(listOf(FileEntry("docs/intro.md", 20), FileEntry("app/Main.kt", 40)), next = 2),
            2 to Page(listOf(FileEntry("build.gradle", 15)), next = 3),
            3 to Page(listOf(FileEntry("image.png", 1), FileEntry("app/Util.kt", 18)), next = null),
        )
        val expectedLines = 40L + 18L // считаем заранее: Main.kt + Util.kt
        val client = PageClient(pages)

        val result = FileImport(client, "kt", 3).run()

        assertEquals(ImportProgress(ImportStatus.DONE, 2, expectedLines), result)
        assertEquals(pages.keys.sorted(), client.requestedPages, "импорт дочитал до последней страницы")
    }
}
