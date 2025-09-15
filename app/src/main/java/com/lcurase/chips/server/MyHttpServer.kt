package com.lcurase.chips.server

// server/MyHttpServer.kt
import fi.iki.elonen.NanoHTTPD
import android.content.Context
import android.util.JsonWriter
import com.lcurase.chips.data.AppDatabase
import com.lcurase.chips.data.User
import kotlinx.coroutines.runBlocking
import java.io.StringWriter

class MyHttpServer(private val context: Context, port: Int) : NanoHTTPD(port) {

    private val userDao = AppDatabase.getDatabase(context).userDao()

    override fun serve(session: IHTTPSession): Response {
        return when (session.uri) {
            "/" -> serveHtml()
            "/api/users" -> serveUsersJson()
            else -> newFixedLengthResponse(Response.Status.NOT_FOUND, MIME_PLAINTEXT, "Not Found")
        }
    }

    private fun serveHtml(): Response {
        val html = context.assets.open("index.html").bufferedReader().use { it.readText() }
        return newFixedLengthResponse(html)
    }

    private fun serveUsersJson(): Response {
        val users = try {
            runBlocking { // ✅ 在协程中调用 suspend 函数
                userDao.getUsersSync()
            }
        } catch (e: Exception) {
            e.printStackTrace()
            emptyList()
        }


        val json = usersToJson(users)
        return newFixedLengthResponse(json).apply {
            addHeader("Access-Control-Allow-Origin", "*")
            addHeader("Content-Type", "application/json")
        }
    }

    private fun usersToJson(users: List<User>): String {
        val writer = StringWriter()
        val json = JsonWriter(writer)
        json.beginArray()
        users.forEach {
            json.beginObject()
            json.name("id").value(it.id)
            json.name("name").value(it.name)
            json.name("avatarUrl").value(it.avatarUrl)
            json.name("personalScore").value(it.personalScore)
            json.name("spent").value(it.spent)
            json.name("reclaimed").value(it.reclaimed)
            json.name("logs").value(it.logs)
            json.endObject()
        }
        json.endArray()
        json.close()
        return writer.toString()
    }
}