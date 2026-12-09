package com.jarvis.assistant

import android.Manifest
import android.annotation.SuppressLint
import android.app.ActivityManager
import android.app.SearchManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.provider.AlarmClock
import android.provider.ContactsContract
import android.provider.Settings
import android.accessibilityservice.AccessibilityService
import android.telecom.TelecomManager
import android.telephony.SmsManager
import androidx.core.content.ContextCompat
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class Action(
    val skill: String,
    val args: Map<String, String> = emptyMap(),
    val say: String? = null
)

/** Everything Jarvis can physically do on the phone. */
class Skills(private val ctx: Context) {

    companion object {
        /** Shown to the LLM so it can trigger skills too. */
        val CATALOG = """
- open_app {name}: open an installed app by its name
- close_app {name}: close / force-stop an app
- call_answer: answer the ringing call
- call_end: reject the ringing call or hang up
- dial {who}: call a contact name or a phone number
- send_sms {to, text}: text a contact name or number
- flashlight {state: on|off|toggle}
- volume {level: up|down|0-100}
- time_date, battery
- system {do: home|back|recents|notifications|screenshot|lock|quick_settings}
- timer {seconds}
- alarm {hour (0-23), minute}
- web_search {query}, play_media {query}, navigate {place}
- remember {text}, recall
- settings_panel {panel: wifi|bluetooth|volume|nfc}
""".trimIndent()
    }

    private val pm = ctx.packageManager
    private var torchOn = false

    private fun granted(p: String) =
        ContextCompat.checkSelfPermission(ctx, p) == PackageManager.PERMISSION_GRANTED

    private fun launch(i: Intent) {
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        ctx.startActivity(i)
    }

    fun run(a: Action): String {
        val r = try {
            exec(a)
        } catch (e: SecurityException) {
            "Sorry, I'm missing a permission for that."
        } catch (e: Exception) {
            "Sorry, that failed: ${e.message}"
        }
        val say = a.say
        return if (say != null && !r.startsWith("Sorry")) say else r
    }

    private fun exec(a: Action): String {
        fun g(k: String) = a.args[k].orEmpty()
        return when (a.skill) {
            "open_app" -> openApp(g("name"))
            "close_app" -> closeApp(g("name"))
            "call_answer" -> answerCall()
            "call_end" -> endCall()
            "dial" -> dial(g("who"))
            "send_sms" -> sms(g("to"), g("text"))
            "flashlight" -> torch(g("state"))
            "volume" -> volume(g("level"))
            "time_date" -> SimpleDateFormat("EEEE, d MMMM yyyy, h:mm a", Locale.getDefault()).format(Date())
            "battery" -> {
                val bm = ctx.getSystemService(BatteryManager::class.java)
                "Battery is at ${bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)} percent."
            }
            "system" -> system(g("do"))
            "timer" -> {
                val secs = g("seconds").toIntOrNull() ?: return "Sorry, how long should the timer be?"
                launch(Intent(AlarmClock.ACTION_SET_TIMER)
                    .putExtra(AlarmClock.EXTRA_LENGTH, secs)
                    .putExtra(AlarmClock.EXTRA_SKIP_UI, true))
                "Timer set for $secs seconds."
            }
            "alarm" -> {
                val h = g("hour").toIntOrNull() ?: return "Sorry, what time?"
                val m = g("minute").toIntOrNull() ?: 0
                launch(Intent(AlarmClock.ACTION_SET_ALARM)
                    .putExtra(AlarmClock.EXTRA_HOUR, h)
                    .putExtra(AlarmClock.EXTRA_MINUTES, m)
                    .putExtra(AlarmClock.EXTRA_SKIP_UI, true))
                "Alarm set for %d:%02d.".format(h, m)
            }
            "web_search" -> {
                launch(Intent(Intent.ACTION_WEB_SEARCH).putExtra(SearchManager.QUERY, g("query")))
                "Searching for ${g("query")}."
            }
            "play_media" -> {
                launch(Intent(Intent.ACTION_VIEW,
                    Uri.parse("https://www.youtube.com/results?search_query=" + Uri.encode(g("query")))))
                "Playing ${g("query")}."
            }
            "navigate" -> {
                launch(Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=" + Uri.encode(g("place")))))
                "Navigating to ${g("place")}."
            }
            "remember" -> remember(g("text"))
            "recall" -> recall().ifBlank { "I don't have anything stored yet." }
            "settings_panel" -> panel(g("panel"))
            "none" -> a.say ?: ""
            else -> "Sorry, I don't have a skill called ${a.skill}."
        }
    }

    // ------------------------------------------------------------------ apps

    fun findPackage(query: String): String? {
        val n = query.lowercase().trim().removePrefix("the ").removeSuffix(" app").trim()
        val main = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val list = pm.queryIntentActivities(main, 0)
            .map { it.loadLabel(pm).toString().lowercase() to it.activityInfo.packageName }
        return (list.firstOrNull { it.first == n }
            ?: list.firstOrNull { it.first.startsWith(n) }
            ?: list.firstOrNull { it.first.contains(n) })?.second
    }

    private fun openApp(name: String): String {
        val pkg = findPackage(name) ?: return "Sorry, I couldn't find an app called $name."
        val i = pm.getLaunchIntentForPackage(pkg) ?: return "Sorry, I can't launch $name."
        launch(i)
        return "Opening $name."
    }

    private fun closeApp(name: String): String {
        val pkg = findPackage(name) ?: return "Sorry, I couldn't find an app called $name."
        ctx.getSystemService(ActivityManager::class.java).killBackgroundProcesses(pkg)
        if (JarvisAccessibilityService.instance == null)
            return "I stopped $name's background processes. For a full force-stop, enable Jarvis in Accessibility settings."
        JarvisAccessibilityService.arm()
        launch(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg")))
        return "Closing $name."
    }

    // ----------------------------------------------------------------- calls

    @SuppressLint("MissingPermission")
    private fun answerCall(): String {
        if (!granted(Manifest.permission.ANSWER_PHONE_CALLS)) return "Sorry, I need the answer-calls permission."
        ctx.getSystemService(TelecomManager::class.java).acceptRingingCall()
        return "Answering."
    }

    @SuppressLint("MissingPermission")
    private fun endCall(): String {
        if (!granted(Manifest.permission.ANSWER_PHONE_CALLS)) return "Sorry, I need the answer-calls permission."
        val ok = ctx.getSystemService(TelecomManager::class.java).endCall()
        return if (ok) "Call ended." else "Sorry, there's no call to end."
    }

    private fun dial(who: String): String {
        if (!granted(Manifest.permission.CALL_PHONE)) return "Sorry, I need the phone permission."
        val digits = who.filter { it.isDigit() || it == '+' }
        val num = if (who.none { it.isLetter() } && digits.length >= 3) digits
        else (lookupNumber(who) ?: return "Sorry, I couldn't find $who in your contacts.")
        launch(Intent(Intent.ACTION_CALL, Uri.parse("tel:" + Uri.encode(num))))
        return "Calling $who."
    }

    fun lookupNumber(name: String): String? {
        if (!granted(Manifest.permission.READ_CONTACTS)) return null
        val phone = ContactsContract.CommonDataKinds.Phone.CONTENT_URI
        ctx.contentResolver.query(
            phone,
            arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER),
            "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ?",
            arrayOf("%$name%"), null
        )?.use { c -> if (c.moveToFirst()) return c.getString(0) }
        return null
    }

    fun callerName(number: String): String? {
        if (!granted(Manifest.permission.READ_CONTACTS)) return null
        val uri = Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(number))
        ctx.contentResolver.query(uri, arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME), null, null, null)
            ?.use { c -> if (c.moveToFirst()) return c.getString(0) }
        return null
    }

    @Suppress("DEPRECATION")
    private fun smsManager(): SmsManager =
        if (Build.VERSION.SDK_INT >= 31) ctx.getSystemService(SmsManager::class.java) else SmsManager.getDefault()

    private fun sms(to: String, text: String): String {
        if (!granted(Manifest.permission.SEND_SMS)) return "Sorry, I need the SMS permission."
        if (text.isBlank()) return "Sorry, what should the message say?"
        val digits = to.filter { it.isDigit() || it == '+' }
        val num = if (to.none { it.isLetter() } && digits.length >= 3) digits
        else (lookupNumber(to) ?: return "Sorry, I couldn't find $to in your contacts.")
        val sm = smsManager()
        sm.sendMultipartTextMessage(num, null, sm.divideMessage(text), null, null)
        return "Message sent to $to."
    }

    // --------------------------------------------------------------- device

    private fun torch(state: String): String {
        val cm = ctx.getSystemService(CameraManager::class.java)
        val id = cm.cameraIdList.firstOrNull {
            cm.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
        } ?: return "Sorry, this phone has no flashlight."
        val want = when (state) {
            "on" -> true
            "off" -> false
            else -> !torchOn
        }
        cm.setTorchMode(id, want)
        torchOn = want
        return if (want) "Flashlight on." else "Flashlight off."
    }

    private fun volume(level: String): String {
        val am = ctx.getSystemService(AudioManager::class.java)
        when (level) {
            "up" -> am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI)
            "down" -> am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI)
            else -> {
                val pct = level.toIntOrNull()?.coerceIn(0, 100) ?: return "Sorry, what volume level?"
                val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                am.setStreamVolume(AudioManager.STREAM_MUSIC, max * pct / 100, AudioManager.FLAG_SHOW_UI)
            }
        }
        return "Done."
    }

    private fun panel(p: String): String {
        val i = when (p) {
            "wifi" -> Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY)
            "volume" -> Intent(Settings.Panel.ACTION_VOLUME)
            "nfc" -> Intent(Settings.Panel.ACTION_NFC)
            "bluetooth" -> Intent(Settings.ACTION_BLUETOOTH_SETTINGS)
            else -> return "Sorry, I don't know that settings panel."
        }
        launch(i)
        return "Opening $p settings."
    }

    private fun system(d: String): String {
        val acc = JarvisAccessibilityService.instance
            ?: return "Sorry, please enable Jarvis in Accessibility settings first."
        val code = when (d) {
            "home" -> AccessibilityService.GLOBAL_ACTION_HOME
            "back" -> AccessibilityService.GLOBAL_ACTION_BACK
            "recents" -> AccessibilityService.GLOBAL_ACTION_RECENTS
            "notifications" -> AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS
            "quick_settings" -> AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS
            "screenshot" -> AccessibilityService.GLOBAL_ACTION_TAKE_SCREENSHOT
            "lock" -> AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN
            else -> return "Sorry, I can't do $d."
        }
        acc.performGlobalAction(code)
        return "Done."
    }

    // --------------------------------------------------------------- memory

    private val memFile get() = File(ctx.filesDir, "memory.txt")
    fun recall(): String = if (memFile.exists()) memFile.readText().trim() else ""
    private fun remember(t: String): String {
        memFile.appendText(t.trim() + "\n")
        return "Noted."
    }
}
