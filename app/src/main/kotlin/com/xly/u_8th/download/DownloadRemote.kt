package com.xly.u_8th.download

import android.content.Context
import com.xly.u_8th.EighthApplication
import com.xly.u_8th.remote.HttpRequest
import com.xly.u_8th.remote.HttpResponse
import com.xly.u_8th.remote.Json

/**
 * Descargas desde la web del ordenador: la cola es la misma del móvil y
 * los MP3 se guardan en su carpeta de música.
 *
 * - `GET  /api/downloads` → estado de la cola.
 * - `POST /api/downloads {url}` → encola un enlace.
 * - `POST /api/downloads/cancel {job | item | all}`
 * - `POST /api/downloads/retry {job | item}`
 * - `POST /api/downloads/clear` → quita los terminados.
 */
class DownloadRemote(private val context: Context) {

    fun route(req: HttpRequest): HttpResponse? {
        if (!req.path.startsWith("/api/downloads")) return null
        val body = req.bodyText
        return when {
            req.path == "/api/downloads" && req.method == "GET" -> state()
            req.path == "/api/downloads" && req.method == "POST" -> {
                val url = Json.stringField(body, "url").orEmpty()
                Downloads.enqueue(context, url)?.let { error(it) } ?: state()
            }
            req.path == "/api/downloads/cancel" && req.method == "POST" -> {
                when {
                    Json.boolField(body, "all") == true -> Downloads.cancelAll()
                    Json.longField(body, "item") != null -> Downloads.cancelItem(Json.longField(body, "item")!!)
                    Json.longField(body, "job") != null -> Downloads.cancelJob(Json.longField(body, "job")!!)
                }
                state()
            }
            req.path == "/api/downloads/retry" && req.method == "POST" -> {
                Json.longField(body, "item")?.let { Downloads.retryItem(context, it) }
                    ?: Json.longField(body, "job")?.let { Downloads.retryJob(context, it) }
                state()
            }
            req.path == "/api/downloads/clear" && req.method == "POST" -> {
                Downloads.clearFinished()
                state()
            }
            else -> HttpResponse.text(404, "No encontrado")
        }
    }

    private fun error(message: String) = HttpResponse.json(Json.obj { put("error", message) }, 400)

    private fun state(): HttpResponse {
        val status = DownloadBus.status.value
        val treeUri = EighthApplication.get(context).prefs.getTreeUri()
        return HttpResponse.json(
            Json.obj {
                put("folderReady", MusicFolderWriter.canWrite(context, treeUri))
                put("running", status.running)
                arr("jobs") {
                    for (j in status.jobs) obj {
                        put("id", j.id)
                        put("title", if (j.single) j.items.firstOrNull()?.title ?: j.title else j.title)
                        put("url", j.url)
                        put("single", j.single)
                        put("resolving", j.resolving)
                        put("active", j.active)
                        put("error", j.error)
                        put("progress", j.progress)
                        put("done", j.done)
                        put("failed", j.failed)
                        arr("items") {
                            for (i in j.items) obj {
                                put("id", i.id)
                                put("i", i.index)
                                put("t", i.title)
                                put("a", i.artist)
                                put("st", i.state.name.lowercase())
                                put("p", i.progress)
                                put("err", i.error)
                            }
                        }
                    }
                }
            },
        )
    }
}
