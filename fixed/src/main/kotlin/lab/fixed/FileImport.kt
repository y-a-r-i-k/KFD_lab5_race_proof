package lab.fixed

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.launch

/**
 * Холодный поток всех файлов, начиная со страницы [startPage].
 * Пока поток не собирают, страницы не загружаются. Каждый новый сбор снова начинает с [startPage].
 * Страницы читаются последовательно: следующую запрашиваем, только когда сборщику нужны ещё записи.
 */
fun PageSource.files(startPage: Int = 1): Flow<FileEntry> = flow {
    var number: Int? = startPage
    while (number != null) {
        val page = loadPage(number)
        for (entry in page.entries) emit(entry)
        number = page.next
    }
}

/** Первые [limit] файлов с расширением [extension]. После лимита `take` останавливает чтение страниц. */
fun PageSource.matchingFiles(extension: String, limit: Int): Flow<FileEntry> {
    require(limit > 0) { "Лимит должен быть положительным: $limit" }
    val ext = extension.removePrefix(".")
    return files()
        .filter { it.path.substringAfterLast('.', missingDelimiterValue = "") == ext }
        .take(limit)
}

enum class ImportStatus { NOT_STARTED, RUNNING, DONE }

/** Значение индикатора: статус, сколько файлов учтено, сумма их строк. */
data class ImportProgress(val status: ImportStatus, val files: Int, val lines: Long)

/** Один импорт: свой индексатор и свой индикатор прогресса. */
class FileImport(
    private val source: PageSource,
    val extension: String,
    val limit: Int,
) {
    init {
        require(limit > 0) { "Лимит должен быть положительным: $limit" }
    }

    // В начале нового импорта создаём новый индексатор.
    private val indexer = Indexer()

    private val _progress = MutableStateFlow(ImportProgress(ImportStatus.NOT_STARTED, 0, 0))

    /** Только для чтения: другой код (и тест) может подписаться или прочитать `progress.value`. */
    val progress: StateFlow<ImportProgress> = _progress.asStateFlow()

    /** Запуск в [scope]. Возвращённый Job вызывающий код может отменить. */
    fun start(scope: CoroutineScope): Job = scope.launch { run() }

    /** Импорт с первой страницы. Возвращает итоговое значение индикатора. */
    suspend fun run(): ImportProgress {
        check(_progress.value.status == ImportStatus.NOT_STARTED) { "Этот импорт уже запускали" }
        _progress.value = _progress.value.copy(status = ImportStatus.RUNNING)
        source.matchingFiles(extension, limit).collect { file ->
            indexer.record(file.path, file.lines)
            publish(ImportStatus.RUNNING) // обновляем после каждого record
        }
        publish(ImportStatus.DONE)
        return _progress.value
    }

    /** Новое значение индикатора по данным индексатора. */
    private fun publish(status: ImportStatus) {
        val stats = indexer.snapshot()
        _progress.value = ImportProgress(status, stats.filesByExtension.values.sum(), stats.totalLines)
    }
}
