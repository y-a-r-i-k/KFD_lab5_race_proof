package lab.fixed

/** Запись о файле: путь и число строк. */
data class FileEntry(val path: String, val lines: Int)

/** Страница списка файлов: записи и номер следующей страницы (null — страниц больше нет). */
data class Page(val entries: List<FileEntry>, val next: Int?)

/** Источник страниц. Через интерфейс импорт не зависит от конкретного клиента. */
fun interface PageSource {
    suspend fun loadPage(number: Int): Page
}

/** Готовые данные из таблицы шага 1. */
val DEMO_PAGES: Map<Int, Page> = mapOf(
    1 to Page(listOf(FileEntry("README.md", 30), FileEntry("src/Main.kt", 12)), next = 2),
    2 to Page(
        listOf(FileEntry("src/Parser.kt", 7), FileEntry("logo.svg", 40), FileEntry("src/Report.kt", 5)),
        next = 3,
    ),
    3 to Page(listOf(FileEntry("src/Cache.kt", 9), FileEntry("notes.txt", 4)), next = null),
)

/** Клиент, который отдаёт страницы из памяти и ведёт журнал запросов. */
class PageClient(private val pages: Map<Int, Page> = DEMO_PAGES) : PageSource {
    // Журнал пишет корутина импорта, а читает тест, поэтому доступ под замком.
    private val log = mutableListOf<Int>()

    /** Копия журнала запрошенных страниц. */
    val requestedPages: List<Int>
        get() = synchronized(this) { log.toList() }

    override suspend fun loadPage(number: Int): Page {
        // В начале каждого вызова записываем переданный номер.
        synchronized(this) { log += number }
        return pages[number] ?: throw IllegalArgumentException("Нет страницы $number")
    }
}
