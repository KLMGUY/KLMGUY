package io.github.klmguy.resolutiontracker

import android.content.Context
import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.MalformedURLException
import java.net.URL
import java.time.LocalDate
import java.util.concurrent.Executors

/** Holds the local copy of the data and syncs it with the server. */
class Store private constructor(private val context: Context) {
    private val prefs: SharedPreferences = context.getSharedPreferences("tracker", Context.MODE_PRIVATE)
    private val main = Handler(Looper.getMainLooper())
    private val network = Executors.newSingleThreadExecutor()

    @Volatile
    var state: State = prefs.getString("state", null)?.let { State.parse(JSONObject(it)) } ?: State()
        private set

    /** Result of the last sync, for display. */
    @Volatile
    var status = ""
        private set

    /** Called on the main thread when the state or status changes. */
    var onChange: (() -> Unit)? = null

    var url: String
        get() = prefs.getString("url", "")!!
        set(value) = prefs.edit().putString("url", normalizeUrl(value)).apply()
    var token: String
        get() = prefs.getString("token", "")!!
        set(value) = prefs.edit().putString("token", value.trim()).apply()
    var reminderOn: Boolean
        get() = prefs.getBoolean("reminder", true)
        set(value) = prefs.edit().putBoolean("reminder", value).apply()

    /** Minutes after midnight. */
    var reminderTime: Int
        get() = prefs.getInt("reminder_time", 20 * 60)
        set(value) = prefs.edit().putInt("reminder_time", value).apply()

    fun set(date: LocalDate, habit: Habit, value: Double?) {
        update { it.with(date, habit, value, System.currentTimeMillis()) }
        changed()
    }

    @Synchronized
    private fun update(change: (State) -> State) {
        state = change(state)
        prefs.edit().putString("state", state.toJson().toString()).apply()
    }

    private fun changed() {
        main.post {
            TrackerWidget.refresh(context)
            onChange?.invoke()
        }
    }

    /** Runs in the background and calls [done] on the main thread. */
    fun sync(done: () -> Unit = {}) {
        network.execute {
            status = try {
                syncNow()
                "Synced"
            } catch (error: MalformedURLException) {
                "The server address is not valid"
            } catch (error: SyncException) {
                error.message!!
            } catch (error: JSONException) {
                "That address is not a tracker server"
            } catch (error: IOException) {
                "Offline: changes are saved on this phone"
            }
            changed()
            main.post(done)
        }
    }

    private class SyncException(message: String) : Exception(message)

    private fun syncNow() {
        val (url, token) = url to token
        if (url.isEmpty() || token.isEmpty()) throw SyncException("Sync is not set up yet")
        if (!url.startsWith("http://") && !url.startsWith("https://")) throw MalformedURLException()
        if (token.any { it !in '!'..'~' }) throw SyncException("The token has characters that are not allowed")

        val sent = state
        val connection = URL("$url/api/sync").openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 10_000
            connection.readTimeout = 10_000
            connection.doOutput = true
            connection.setRequestProperty("Authorization", "Bearer $token")
            connection.setRequestProperty("Content-Type", "application/json")
            val body = JSONObject().put("changes", sent.pendingJson()).toString()
            connection.outputStream.use { it.write(body.toByteArray()) }
            when (val code = connection.responseCode) {
                200 -> Unit
                401 -> throw SyncException("The server rejected the token")
                else -> throw SyncException("Server error $code")
            }
            val reply = connection.inputStream.use { it.readBytes().decodeToString() }
            val server = State.parseEntries(JSONObject(reply).getJSONArray("entries"))
            update { it.afterSync(sent, server) }
        } finally {
            connection.disconnect()
        }
    }

    companion object {
        private var instance: Store? = null

        @Synchronized
        fun get(context: Context): Store =
            instance ?: Store(context.applicationContext).also { instance = it }
    }
}
