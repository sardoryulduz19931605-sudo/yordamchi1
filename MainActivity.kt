package uz.yordamchi

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.provider.Settings
import android.telephony.SmsManager
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.speech.RecognizerIntent
import android.widget.*
import java.util.Locale

class MainActivity : Activity() {
    private lateinit var input: EditText
    private lateinit var status: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        input = EditText(this).apply { hint = "Buyruq yozing" }
        status = TextView(this).apply { textSize = 18f }
        val mic = Button(this).apply { text = "🎤 Gapirish"; setOnClickListener { listen() } }
        val run = Button(this).apply {
            text = "Bajarish"
            setOnClickListener { execute(input.text.toString()) }
        }
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 160, 48, 48)
            val access = Button(context).apply {
                text = "Telegram uchun ruxsat"
                setOnClickListener { open(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
            }
            addView(input); addView(mic); addView(run); addView(access); addView(status)
        })
        requestPermissions(arrayOf(Manifest.permission.READ_CONTACTS,
            Manifest.permission.CALL_PHONE, Manifest.permission.SEND_SMS), 2)
    }

    private fun listen() {
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "uz-UZ")
        try { startActivityForResult(i, 1) }
        catch (e: Exception) { status.text = "Ovoz tanish xizmati topilmadi" }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != 1 || resultCode != RESULT_OK) return
        val text = data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull() ?: return
        input.setText(text)
        execute(text)
    }

    // Apostrof turlarini olib tashlaydi: "qo‘ng‘iroq" -> "qongiroq"
    private fun clean(s: String) = s.lowercase(Locale.ROOT).replace(Regex("['’‘ʻʼ`]"), "")

    private fun execute(command: String) {
        val c = clean(command)
        val words = command.trim().split(Regex("\\s+"))
        status.text = "Buyruq: $command"
        val cut = words.indexOfFirst { clean(it) == "matn" }
        val message = if (cut >= 0) words.drop(cut + 1).joinToString(" ") else ""
        val head = if (cut >= 0) words.take(cut) else words
        val skip = setOf("sms", "telegram", "telegramdan", "qongiroq", "qil", "yoz", "yubor", "ga")
        val name = head.filter { clean(it) !in skip }.joinToString(" ")

        when {
            c.contains("qongiroq") -> withContact(name) { who, number ->
                confirm("$who ($number) ga qo‘ng‘iroq qilaymi?") {
                    open(Intent(Intent.ACTION_CALL, Uri.parse("tel:" + Uri.encode(number))))
                }
            }
            words.any { clean(it) == "sms" } && message.isNotEmpty() -> withContact(name) { who, number ->
                confirm("$who ($number) ga SMS:\n$message") {
                    try {
                        @Suppress("DEPRECATION")
                        val sms = SmsManager.getDefault()
                        sms.sendMultipartTextMessage(number, null, sms.divideMessage(message), null, null)
                        status.text = "SMS yuborishga berildi"
                    } catch (e: Exception) { status.text = "SMS yuborilmadi: ruxsatni tekshiring" }
                }
            }
            c.startsWith("telegram") && message.isNotEmpty() -> withContact(name) { who, number ->
                confirm("Telegram: $who ($number)\n$message") { telegram(number, message) }
            }
            listOf("youtube", "yutub", "musiqa", "kino", "video").any { c.contains(it) } -> {
                val skip = setOf("youtube", "youtubeni", "youtubedan", "youtubeda", "yutub",
                    "yutubni", "yutubdan", "och", "top", "qoy", "ber")
                val query = words.filter { clean(it) !in skip }.joinToString(" ")
                val url = if (query.isEmpty()) "https://www.youtube.com"
                    else "https://www.youtube.com/results?search_query=" + Uri.encode(query)
                open(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
            }
            c.contains("telegram") -> {
                val i = packageManager.getLaunchIntentForPackage("org.telegram.messenger")
                if (i != null) open(i) else status.text = "Telegram topilmadi"
            }
            else -> status.text = "Tushunmadim: $command"
        }
    }

    private fun confirm(question: String, action: () -> Unit) {
        AlertDialog.Builder(this).setMessage(question)
            .setPositiveButton("Ha") { _, _ -> action() }
            .setNegativeButton("Yo‘q", null).show()
    }

    private fun withContact(name: String, action: (String, String) -> Unit) {
        if (name.isBlank()) { status.text = "Ismni ayting"; return }
        if (checkSelfPermission(Manifest.permission.READ_CONTACTS) != 0) {
            status.text = "Kontaktlarga ruxsat bering"; return
        }
        var found = search(name)
        if (found.isEmpty()) found = search(name.replace(Regex("(ga|ka|qa|ni)$"), ""))
        if (found.isEmpty()) { status.text = "Kontakt topilmadi: $name"; return }
        val labels = found.map { "${it.first}: ${it.second}" }.toTypedArray()
        AlertDialog.Builder(this).setTitle("Qaysi biri?")
            .setItems(labels) { _, i -> action(found[i].first, found[i].second) }.show()
    }

    private fun search(name: String): List<Pair<String, String>> {
        val list = mutableListOf<Pair<String, String>>()
        contentResolver.query(Phone.CONTENT_URI, arrayOf(Phone.DISPLAY_NAME, Phone.NUMBER),
            null, null, null)?.use {
            while (it.moveToNext()) {
                val who = it.getString(0) ?: continue
                val number = it.getString(1)?.replace(Regex("[^0-9+]"), "") ?: continue
                if (clean(who).contains(clean(name))) list.add(who to number)
            }
        }
        return list.distinct()
    }

    private fun telegram(number: String, message: String) {
        var digits = number.filter { it.isDigit() }
        if (digits.length == 9) digits = "998$digits"
        AutoService.message = message
        AutoService.until = System.currentTimeMillis() + 10_000
        val uri = Uri.parse("tg://resolve?phone=$digits&text=" + Uri.encode(message))
        open(Intent(Intent.ACTION_VIEW, uri).setPackage("org.telegram.messenger"))
    }

    private fun open(i: Intent) {
        try { startActivity(i) }
        catch (e: Exception) { status.text = "Ochib bo‘lmadi" }
    }
}
