package ir.mostafa.pillreminder

import android.Manifest
import android.app.*
import android.content.*
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.media.AudioAttributes
import android.media.Ringtone
import android.media.RingtoneManager
import android.net.Uri
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.*
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

data class Pill(val id: Int, val name: String, val intervalHours: Int, val nextAt: Long, val stockCount: Int = -1)

class MainActivity : Activity() {
    private val prefs by lazy { getSharedPreferences("pill_data", MODE_PRIVATE) }
    private lateinit var list: LinearLayout
    private lateinit var nameInput: EditText
    private lateinit var intervalInput: EditText
    private lateinit var stockInput: EditText
    private lateinit var soundButton: Button
    private var selectedSoundUri: String? = null
    private val green = Color.rgb(27, 128, 83)
    private val darkGreen = Color.rgb(18, 91, 61)
    private val paleGreen = Color.rgb(231, 246, 237)
    private val ink = Color.rgb(35, 54, 45)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 22)
        selectedSoundUri = prefs.getString("alarm_sound_uri", null)
        createChannels()
        showUi()
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun label(text: String, size: Float = 15f, color: Int = ink, bold: Boolean = false): TextView =
        TextView(this).apply {
            this.text = text; textSize = size; setTextColor(color)
            if (bold) setTypeface(typeface, Typeface.BOLD)
            gravity = Gravity.RIGHT
        }

    private fun styledButton(text: String, primary: Boolean = false, onClick: () -> Unit): Button =
        Button(this).apply {
            this.text = text
            setTextColor(if (primary) Color.WHITE else darkGreen)
            if (Build.VERSION.SDK_INT >= 21) backgroundTintList = android.content.res.ColorStateList.valueOf(if (primary) green else paleGreen)
            setOnClickListener { onClick() }
        }

    private fun showUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(dp(18), dp(18), dp(18), dp(14)); setBackgroundColor(Color.rgb(246, 250, 247))
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(18), dp(18), dp(18), dp(18))
            setBackgroundColor(darkGreen)
        }
        header.addView(label("یادآور دارو", 25f, Color.WHITE, true))
        header.addView(TextView(this).apply {
            text = "برنامه‌ریزی ساده و منظم مصرف دارو"; textSize = 13f
            setTextColor(Color.rgb(222, 243, 230)); gravity = Gravity.RIGHT; setPadding(0, dp(5), 0, 0)
        })
        root.addView(header, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(16) })

        val form = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(14), dp(12), dp(14), dp(12))
            setBackgroundColor(Color.WHITE)
        }
        form.addView(label("افزودن داروی جدید", 18f, darkGreen, true))
        form.addView(label("نام دارو", 14f).apply { setPadding(0, dp(10), 0, 0) })
        nameInput = EditText(this).apply {
            hint = "مثلاً: ویتامین D"; textSize = 16f; setSingleLine(true); setPadding(dp(10), dp(7), dp(10), dp(7))
        }
        form.addView(nameInput, LinearLayout.LayoutParams(-1, dp(52)))
        form.addView(label("هر چند ساعت یک‌بار مصرف شود؟", 14f).apply { setPadding(0, dp(8), 0, 0) })
        intervalInput = EditText(this).apply {
            hint = "مثلاً ۸"; textSize = 16f; inputType = android.text.InputType.TYPE_CLASS_NUMBER
            setSingleLine(true); setPadding(dp(10), dp(7), dp(10), dp(7))
        }
        form.addView(intervalInput, LinearLayout.LayoutParams(-1, dp(52)))
        form.addView(label("تعداد قرص موجود (اختیاری)", 14f).apply { setPadding(0, dp(8), 0, 0) })
        stockInput = EditText(this).apply {
            hint = "مثلاً ۳۰؛ خالی = بدون پیگیری موجودی"; textSize = 14f
            inputType = android.text.InputType.TYPE_CLASS_NUMBER; setSingleLine(true)
            setPadding(dp(10), dp(7), dp(10), dp(7))
        }
        form.addView(stockInput, LinearLayout.LayoutParams(-1, dp(48)))
        form.addView(TextView(this).apply {
            text = "اولین یادآوری، به‌اندازه همین فاصله از زمان ثبت محاسبه می‌شود."
            textSize = 12f; setTextColor(Color.GRAY); gravity = Gravity.RIGHT
        })
        form.addView(styledButton("＋ افزودن یادآور", true) { addPill() }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
        root.addView(form, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(12) })
        soundButton = styledButton(selectedSoundLabel()) { chooseSound() }
        root.addView(soundButton, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })
        val headerActions = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        headerActions.addView(styledButton("☰ ابزارها") { showToolsMenu() },
            LinearLayout.LayoutParams(-1, -2))
        root.addView(headerActions, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(12) })
        root.addView(label("داروهای من", 19f, darkGreen, true).apply { setPadding(0, dp(5), 0, dp(8)) })
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(ScrollView(this).apply { addView(list) }, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
        renderList()
    }


    private fun showToolsMenu() {
        val options = arrayOf("تاریخچه مصرف دارو", "محاسبه BMI")
        AlertDialog.Builder(this).setTitle("ابزارهای سلامت")
            .setItems(options) { _, which ->
                when (which) {
                    0 -> showHistory()
                    1 -> showBmiCalculator()
                }
            }.setNegativeButton("بستن", null).show()
    }

    private fun showHistory() {
        val arr = try { JSONArray(prefs.getString("dose_history", "[]")) } catch (_: Exception) { JSONArray() }
        if (arr.length() == 0) {
            AlertDialog.Builder(this).setTitle("تاریخچه مصرف")
                .setMessage("هنوز مصرفی از طریق گزینه «مصرف شد» ثبت نشده است.")
                .setPositiveButton("باشه", null).show()
            return
        }
        val lines = (arr.length() - 1 downTo 0).mapNotNull { i ->
            arr.optJSONObject(i)?.let { o ->
                val date = SimpleDateFormat("yyyy/MM/dd  HH:mm", Locale.getDefault()).format(Date(o.optLong("at")))
                "• " + o.optString("name") + " — " + date
            }
        }
        val content = TextView(this).apply {
            text = lines.joinToString("\\n"); textSize = 14f; setTextColor(ink)
            setPadding(dp(18), dp(12), dp(18), dp(12))
        }
        AlertDialog.Builder(this).setTitle("تاریخچه مصرف دارو")
            .setView(ScrollView(this).apply { addView(content) })
            .setPositiveButton("بستن", null)
            .setNeutralButton("پاک کردن تاریخچه") { _, _ -> prefs.edit().remove("dose_history").apply() }
            .show()
    }

    private fun showBmiCalculator() {
        val panel = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(8), dp(4), dp(8), dp(4)) }
        val weight = EditText(this).apply {
            hint = "وزن به کیلوگرم (مثلاً ۷۵)"
            inputType = android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL
            setSingleLine(true)
        }
        val height = EditText(this).apply {
            hint = "قد به سانتی‌متر (مثلاً ۱۸۰)"
            inputType = android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL
            setSingleLine(true)
        }
        panel.addView(label("وزن", 14f, darkGreen, true)); panel.addView(weight)
        panel.addView(label("قد", 14f, darkGreen, true).apply { setPadding(0, dp(8), 0, 0) }); panel.addView(height)
        val result = label("", 16f, darkGreen, true).apply { setPadding(0, dp(12), 0, 0) }
        panel.addView(result)
        panel.addView(label("BMI فقط یک شاخص غربالگری است و به‌تنهایی تشخیص پزشکی محسوب نمی‌شود.", 12f, Color.GRAY).apply { setPadding(0, dp(8), 0, 0) })
        val dialog = AlertDialog.Builder(this).setTitle("محاسبه شاخص توده بدنی (BMI)")
            .setView(panel).setNegativeButton("بستن", null).setPositiveButton("محاسبه", null).create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                fun parseLocalizedNumber(raw: String): Double? {
                    val normalized = raw.map { ch ->
                        when (ch) {
                            '۰' -> '0'; '۱' -> '1'; '۲' -> '2'; '۳' -> '3'; '۴' -> '4'
                            '۵' -> '5'; '۶' -> '6'; '۷' -> '7'; '۸' -> '8'; '۹' -> '9'
                            '٠' -> '0'; '١' -> '1'; '٢' -> '2'; '٣' -> '3'; '٤' -> '4'
                            '٥' -> '5'; '٦' -> '6'; '٧' -> '7'; '٨' -> '8'; '٩' -> '9'
                            else -> ch
                        }
                    }.joinToString("").replace(',', '.')
                    return normalized.toDoubleOrNull()
                }
                val w = parseLocalizedNumber(weight.text.toString())
                val hCm = parseLocalizedNumber(height.text.toString())
                if (w == null || w <= 0.0 || w > 500.0) { weight.error = "وزن معتبر به کیلوگرم وارد کن"; return@setOnClickListener }
                if (hCm == null || hCm < 50.0 || hCm > 250.0) { height.error = "قد معتبر به سانتی‌متر وارد کن"; return@setOnClickListener }
                val bmi = w / ((hCm / 100.0) * (hCm / 100.0))
                val category = when { bmi < 18.5 -> "کمبود وزن"; bmi < 25.0 -> "محدوده معمول"; bmi < 30.0 -> "اضافه‌وزن"; else -> "چاقی" }
                result.text = "BMI شما: " + String.format(Locale.US, "%.1f", bmi) + "\nوضعیت: " + category
            }
        }
        dialog.show()
    }

    private fun selectedSoundLabel() =
        if (selectedSoundUri == null) "♪ صدای هشدار: پیش‌فرض گوشی (برای انتخاب لمس کن)"
        else "♪ صدای هشدار انتخاب شده (برای تغییر لمس کن)"

    private fun chooseSound() {
        val picker = Intent(RingtoneManager.ACTION_RINGTONE_PICKER).apply {
            putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALARM)
            putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, "انتخاب صدای زنگ یادآور")
            putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
            putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
            selectedSoundUri?.let { putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, Uri.parse(it)) }
        }
        startActivityForResult(picker, 41)
    }

    @Deprecated("Deprecated API retained for compatibility")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 41 && resultCode == RESULT_OK) {
            @Suppress("DEPRECATION")
            val picked: Uri? = data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
            selectedSoundUri = picked?.toString()
            prefs.edit().putString("alarm_sound_uri", selectedSoundUri).apply()
            soundButton.text = selectedSoundLabel()
            Toast.makeText(this, "صدای هشدار ذخیره شد", Toast.LENGTH_SHORT).show()
        }
    }

    private fun allPills(): MutableList<Pill> {
        val arr = try { JSONArray(prefs.getString("items", "[]")) } catch (_: Exception) { JSONArray() }
        val out = mutableListOf<Pill>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val interval = o.optInt("intervalHours", 24).coerceIn(1, 168)
            val stock = o.optInt("stockCount", -1)
            val legacyHour = o.optInt("hour", 9)
            val legacyMinute = o.optInt("minute", 0)
            val next = o.optLong("nextAt", 0L).takeIf { it > 0L } ?: run {
                val cal = java.util.Calendar.getInstance().apply {
                    set(java.util.Calendar.HOUR_OF_DAY, legacyHour); set(java.util.Calendar.MINUTE, legacyMinute)
                    set(java.util.Calendar.SECOND, 0); set(java.util.Calendar.MILLISECOND, 0)
                    if (timeInMillis <= System.currentTimeMillis()) add(java.util.Calendar.DAY_OF_YEAR, 1)
                }
                cal.timeInMillis
            }
            out.add(Pill(o.optInt("id"), o.optString("name"), interval, next, stock))
        }
        return out
    }

    private fun save(items: List<Pill>) {
        val arr = JSONArray()
        items.forEach { p -> arr.put(JSONObject().put("id", p.id).put("name", p.name).put("intervalHours", p.intervalHours).put("nextAt", p.nextAt).put("stockCount", p.stockCount)) }
        prefs.edit().putString("items", arr.toString()).apply()
    }

    private fun addPill() {
        val name = nameInput.text.toString().trim()
        val interval = intervalInput.text.toString().toIntOrNull()
        if (name.isEmpty()) { nameInput.error = "نام دارو را وارد کنید"; return }
        if (interval == null || interval !in 1..168) { intervalInput.error = "فاصله را بین ۱ تا ۱۶۸ ساعت وارد کنید"; return }
        val stockText = stockInput.text.toString().trim()
        val stock = if (stockText.isEmpty()) -1 else stockText.toIntOrNull()
        if (stock == null || stock < 0) { stockInput.error = "تعداد معتبر وارد کنید یا خالی بگذارید"; return }
        val items = allPills()
        val id = (items.maxOfOrNull { it.id } ?: 0) + 1
        val pill = Pill(id, name, interval, System.currentTimeMillis() + TimeUnit.HOURS.toMillis(interval.toLong()), stock)
        items.add(pill); save(items); schedule(pill)
        nameInput.text.clear(); intervalInput.text.clear(); stockInput.text.clear(); renderList()
        Toast.makeText(this, "یادآور ثبت شد", Toast.LENGTH_SHORT).show()
    }

    private fun renderList() {
        list.removeAllViews()
        val items = allPills()
        if (items.isEmpty()) list.addView(label("هنوز دارویی ثبت نکرده‌ای.", 14f, Color.GRAY).apply { setPadding(dp(10), dp(20), dp(10), dp(20)) })
        items.forEach { p ->
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL; setPadding(dp(14), dp(10), dp(14), dp(10)); setBackgroundColor(Color.WHITE)
            }
            card.addView(label(p.name, 17f, darkGreen, true))
            val date = SimpleDateFormat("yyyy/MM/dd  HH:mm", Locale.getDefault()).format(Date(p.nextAt))
            card.addView(label("هر " + p.intervalHours + " ساعت  •  نوبت بعدی: " + date, 12f, Color.DKGRAY).apply { setPadding(0, dp(4), 0, dp(3)) })
            if (p.stockCount >= 0) {
                val warning = if (p.stockCount == 0) " • موجودی تمام شده" else if (p.stockCount <= 5) " • موجودی رو به اتمام" else ""
                val color = if (p.stockCount <= 5) Color.rgb(190, 65, 45) else darkGreen
                card.addView(label("موجودی: " + p.stockCount + " عدد" + warning, 12f, color, true).apply { setPadding(0, 0, 0, dp(6)) })
            }
            val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.LEFT }
            actions.addView(styledButton("ویرایش") { editPill(p) })
            actions.addView(styledButton("موجودی") { editStock(p) })
            actions.addView(styledButton("حذف") { cancel(p.id); save(allPills().filterNot { it.id == p.id }); renderList() })
            card.addView(actions)
            list.addView(card, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(9) })
        }
    }

    private fun editStock(p: Pill) {
        val input = EditText(this).apply {
            hint = "تعداد فعلی قرص"; inputType = android.text.InputType.TYPE_CLASS_NUMBER
            setText(if (p.stockCount >= 0) p.stockCount.toString() else "")
        }
        AlertDialog.Builder(this).setTitle("موجودی " + p.name).setView(input)
            .setNegativeButton("انصراف", null)
            .setPositiveButton("ذخیره", null).create().also { dialog ->
                dialog.setOnShowListener {
                    dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                        val count = input.text.toString().trim().toIntOrNull()
                        if (count == null || count < 0) { input.error = "عدد معتبر وارد کنید"; return@setOnClickListener }
                        val updated = allPills().map {
                            if (it.id == p.id) it.copy(stockCount = count) else it
                        }
                        save(updated); renderList(); dialog.dismiss()
                    }
                }
                dialog.show()
            }
    }

    private fun editPill(p: Pill) {
        val panel = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(8), dp(4), dp(8), dp(4)) }
        val name = EditText(this).apply { setText(p.name); hint = "نام دارو"; setSingleLine(true) }
        val interval = EditText(this).apply { setText(p.intervalHours.toString()); hint = "فاصله به ساعت"; inputType = android.text.InputType.TYPE_CLASS_NUMBER; setSingleLine(true) }
        panel.addView(label("نام دارو")); panel.addView(name)
        panel.addView(label("فاصله مصرف (ساعت)").apply { setPadding(0, dp(8), 0, 0) }); panel.addView(interval)
        val dialog = AlertDialog.Builder(this).setTitle("ویرایش دارو").setView(panel).setNegativeButton("انصراف", null).setPositiveButton("ذخیره", null).create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val newName = name.text.toString().trim()
                val newInterval = interval.text.toString().toIntOrNull()
                if (newName.isEmpty()) { name.error = "نام دارو را وارد کنید"; return@setOnClickListener }
                if (newInterval == null || newInterval !in 1..168) { interval.error = "عدد بین ۱ تا ۱۶۸"; return@setOnClickListener }
                cancel(p.id)
                val updated = allPills().map { if (it.id == p.id) Pill(p.id, newName, newInterval, System.currentTimeMillis() + TimeUnit.HOURS.toMillis(newInterval.toLong()), p.stockCount) else it }
                save(updated); updated.firstOrNull { it.id == p.id }?.let { schedule(it) }
                renderList(); dialog.dismiss()
            }
        }
        dialog.show()
    }

    private fun schedule(p: Pill) {
        val alarm = getSystemService(ALARM_SERVICE) as AlarmManager
        val intent = Intent(this, ReminderReceiver::class.java).putExtra("id", p.id).putExtra("name", p.name)
        val pi = PendingIntent.getBroadcast(this, p.id, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !alarm.canScheduleExactAlarms()) alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, p.nextAt, pi)
        else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) alarm.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, p.nextAt, pi)
        else alarm.setExact(AlarmManager.RTC_WAKEUP, p.nextAt, pi)
    }

    private fun cancel(id: Int) {
        val pi = PendingIntent.getBroadcast(this, id, Intent(this, ReminderReceiver::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        (getSystemService(ALARM_SERVICE) as AlarmManager).cancel(pi)
    }

    private fun createChannels() {
        if (Build.VERSION.SDK_INT >= 26) {
            val manager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
            val reminder = NotificationChannel("pill_reminder_actions_v4", "یادآوری مصرف دارو", NotificationManager.IMPORTANCE_HIGH)
            reminder.description = "اعلان دارای گزینه ثبت مصرف دارو"; reminder.setSound(null, null); reminder.enableVibration(true)
            manager.createNotificationChannel(reminder)
            val service = NotificationChannel("pill_alarm_playback", "صدای هشدار فعال", NotificationManager.IMPORTANCE_LOW)
            service.setSound(null, null); manager.createNotificationChannel(service)
        }
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getIntExtra("id", 0)
        val prefs = context.getSharedPreferences("pill_data", Context.MODE_PRIVATE)
        val arr = try { JSONArray(prefs.getString("items", "[]")) } catch (_: Exception) { JSONArray() }
        val index = (0 until arr.length()).firstOrNull { arr.optJSONObject(it)?.optInt("id") == id } ?: return
        val item = arr.optJSONObject(index) ?: return
        val name = item.optString("name", "دارو")
        val interval = item.optInt("intervalHours", 24).coerceIn(1, 168)

        if (intent.action == ACTION_TAKEN) {
            context.stopService(Intent(context, AlarmSoundService::class.java).setAction(AlarmSoundService.ACTION_STOP))
            val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            notificationManager.cancel(30000 + id)

            val history = try { JSONArray(prefs.getString("dose_history", "[]")) } catch (_: Exception) { JSONArray() }
            history.put(JSONObject().put("id", id).put("name", name).put("at", System.currentTimeMillis()))
            while (history.length() > 200) history.remove(0)

            val stock = item.optInt("stockCount", -1)
            if (stock > 0) item.put("stockCount", stock - 1)
            val nextAt = System.currentTimeMillis() + TimeUnit.HOURS.toMillis(interval.toLong())
            item.put("nextAt", nextAt)
            prefs.edit().putString("items", arr.toString()).putString("dose_history", history.toString()).apply()

            if (stock == 1 || (stock > 1 && stock - 1 <= 5)) {
                if (Build.VERSION.SDK_INT >= 26) {
                    notificationManager.createNotificationChannel(NotificationChannel(
                        "pill_stock_alerts", "هشدار موجودی دارو", NotificationManager.IMPORTANCE_DEFAULT))
                }
                val stockBuilder = if (Build.VERSION.SDK_INT >= 26)
                    Notification.Builder(context, "pill_stock_alerts") else Notification.Builder(context).setPriority(Notification.PRIORITY_DEFAULT)
                val message = if (stock == 1) "موجودی " + name + " تمام شد."
                    else "فقط " + (stock - 1) + " عدد از " + name + " باقی مانده است."
                stockBuilder.setSmallIcon(android.R.drawable.ic_dialog_info)
                    .setContentTitle(if (stock == 1) "موجودی دارو تمام شد" else "موجودی دارو کم است")
                    .setContentText(message).setAutoCancel(true)
                notificationManager.notify(60000 + id, stockBuilder.build())
            }
            scheduleNext(context, id, name, nextAt)
            return
        }

        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channelId = "pill_reminder_actions_v4"
        if (Build.VERSION.SDK_INT >= 26) {
            val channel = NotificationChannel(channelId, "یادآوری مصرف دارو", NotificationManager.IMPORTANCE_HIGH)
            channel.description = "اعلان دارای گزینه ثبت مصرف دارو"; channel.setSound(null, null); channel.enableVibration(true)
            manager.createNotificationChannel(channel)
        }
        val takenIntent = Intent(context, ReminderReceiver::class.java).apply { action = ACTION_TAKEN; putExtra("id", id) }
        val takenPending = PendingIntent.getBroadcast(context, 50000 + id, takenIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val builder = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(context, channelId) else Notification.Builder(context).setPriority(Notification.PRIORITY_HIGH)
        builder.setSmallIcon(android.R.drawable.ic_lock_idle_alarm).setContentTitle("زمان مصرف دارو")
            .setContentText("زمان مصرف " + name + " است • هر " + interval + " ساعت")
            .setOngoing(true).setCategory(Notification.CATEGORY_REMINDER)
            .addAction(android.R.drawable.checkbox_on_background, "مصرف شد", takenPending)
        manager.notify(30000 + id, builder.build())

        val serviceIntent = Intent(context, AlarmSoundService::class.java).apply {
            action = AlarmSoundService.ACTION_START; putExtra("id", id); putExtra("name", name)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) context.startForegroundService(serviceIntent) else context.startService(serviceIntent)
    }

    private fun scheduleNext(context: Context, id: Int, name: String, at: Long) {
        val alarm = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val next = Intent(context, ReminderReceiver::class.java).putExtra("id", id).putExtra("name", name)
        val pi = PendingIntent.getBroadcast(context, id, next, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !alarm.canScheduleExactAlarms()) alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) alarm.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        else alarm.setExact(AlarmManager.RTC_WAKEUP, at, pi)
    }

    companion object { const val ACTION_TAKEN = "ir.mostafa.pillreminder.ACTION_TAKEN" }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        val prefs = context.getSharedPreferences("pill_data", Context.MODE_PRIVATE)
        val arr = try { JSONArray(prefs.getString("items", "[]")) } catch (_: Exception) { JSONArray() }
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val id = o.optInt("id"); val name = o.optString("name")
            val interval = o.optInt("intervalHours", 24).coerceIn(1, 168)
            val at = o.optLong("nextAt", 0L).takeIf { it > System.currentTimeMillis() }
                ?: (System.currentTimeMillis() + TimeUnit.HOURS.toMillis(interval.toLong()))
            o.put("nextAt", at)
            val alarm = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            val alarmIntent = Intent(context, ReminderReceiver::class.java).putExtra("id", id).putExtra("name", name)
            val pi = PendingIntent.getBroadcast(context, id, alarmIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !alarm.canScheduleExactAlarms()) alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
            else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) alarm.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
            else alarm.setExact(AlarmManager.RTC_WAKEUP, at, pi)
        }
        prefs.edit().putString("items", arr.toString()).apply()
    }
}

class AlarmSoundService : Service() {
    private var ringtone: Ringtone? = null
    override fun onBind(intent: Intent?): android.os.IBinder? = null
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            ringtone?.stop(); ringtone = null
            if (Build.VERSION.SDK_INT >= 24) stopForeground(STOP_FOREGROUND_REMOVE) else stopForeground(true)
            stopSelf(); return START_NOT_STICKY
        }
        val name = intent?.getStringExtra("name") ?: "دارو"
        if (Build.VERSION.SDK_INT >= 26) {
            val channel = NotificationChannel("pill_alarm_playback", "صدای هشدار فعال", NotificationManager.IMPORTANCE_LOW)
            channel.setSound(null, null); (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).createNotificationChannel(channel)
        }
        val stopIntent = Intent(this, AlarmSoundService::class.java).setAction(ACTION_STOP)
        val stopPending = PendingIntent.getService(this, 9001, stopIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val builder = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(this, "pill_alarm_playback") else Notification.Builder(this)
        builder.setSmallIcon(android.R.drawable.ic_lock_idle_alarm).setContentTitle("هشدار مصرف دارو")
            .setContentText("زمان مصرف " + name + " است").setOngoing(true)
            .addAction(android.R.drawable.ic_media_pause, "توقف صدا", stopPending)
        if (Build.VERSION.SDK_INT >= 29) startForeground(9001, builder.build(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        else startForeground(9001, builder.build())
        playSelectedSound()
        return START_NOT_STICKY
    }

    private fun playSelectedSound() {
        try {
            ringtone?.stop()
            val saved = getSharedPreferences("pill_data", MODE_PRIVATE).getString("alarm_sound_uri", null)
            val uri = saved?.let { Uri.parse(it) } ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ringtone = RingtoneManager.getRingtone(this, uri) ?: RingtoneManager.getRingtone(this, RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION))
            ringtone?.audioAttributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
            if (Build.VERSION.SDK_INT >= 28) ringtone?.isLooping = true
            ringtone?.play()
        } catch (_: Exception) { }
    }
    override fun onDestroy() { ringtone?.stop(); ringtone = null; super.onDestroy() }
    companion object {
        const val ACTION_START = "ir.mostafa.pillreminder.START_ALARM"
        const val ACTION_STOP = "ir.mostafa.pillreminder.STOP_ALARM"
    }
}
