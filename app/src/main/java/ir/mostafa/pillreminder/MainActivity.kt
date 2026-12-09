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

data class Pill(val id: Int, val name: String, val intervalHours: Int, val nextAt: Long)

class MainActivity : Activity() {
    private val prefs by lazy { getSharedPreferences("pill_data", MODE_PRIVATE) }
    private lateinit var list: LinearLayout
    private lateinit var nameInput: EditText
    private lateinit var intervalInput: EditText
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
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; layoutDirection = View.LAYOUT_DIRECTION_RTL; setPadding(dp(14), dp(12), dp(14), dp(8)); setBackgroundColor(Color.rgb(245,248,247)) }
        val header = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(16),dp(12),dp(16),dp(12)); background = rounded(darkGreen,18) }
        val titleBlock = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; layoutDirection = View.LAYOUT_DIRECTION_RTL }
        titleBlock.addView(label("یادآور دارو",22f,Color.WHITE,true))
        titleBlock.addView(TextView(this).apply { text="برنامه مصرف داروهایت را مدیریت کن"; textSize=12f; setTextColor(Color.rgb(215,239,225)); gravity=Gravity.RIGHT })
        header.addView(titleBlock,LinearLayout.LayoutParams(0,-2,1f))
        header.addView(TextView(this).apply { text="✚"; textSize=28f; setTextColor(Color.WHITE); gravity=Gravity.CENTER; background=rounded(Color.rgb(37,145,98),14); setPadding(dp(10),dp(4),dp(10),dp(4)) })
        root.addView(header,LinearLayout.LayoutParams(-1,-2).apply { bottomMargin=dp(10) })
        val actions=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL; gravity=Gravity.CENTER_VERTICAL }
        actions.addView(styledButton("＋ افزودن دارو",true){showAddPillDialog()},LinearLayout.LayoutParams(0,dp(46),1.25f).apply{marginEnd=dp(6)})
        actions.addView(styledButton("☷ ابزارها"){showToolsMenu()},LinearLayout.LayoutParams(0,dp(46),0.9f).apply{marginEnd=dp(6)})
        actions.addView(styledButton("♫"){chooseSound()},LinearLayout.LayoutParams(0,dp(46),0.45f))
        root.addView(actions,LinearLayout.LayoutParams(-1,-2).apply{bottomMargin=dp(10)})
        root.addView(label("برنامه زمان‌بندی",18f,darkGreen,true).apply{setPadding(dp(2),dp(2),dp(2),dp(8))})
        list=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL}
        root.addView(ScrollView(this).apply{isFillViewport=true;addView(list)},LinearLayout.LayoutParams(-1,0,1f))
        setContentView(root);renderList()
    }

    private fun showAddPillDialog() {
        val panel=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;layoutDirection=View.LAYOUT_DIRECTION_RTL;setPadding(dp(8),dp(4),dp(8),dp(4))}
        nameInput=EditText(this).apply{hint="نام دارو";textSize=16f;setSingleLine(true)}
        intervalInput=EditText(this).apply{hint="فاصله مصرف به ساعت؛ مثلاً ۸";textSize=16f;inputType=android.text.InputType.TYPE_CLASS_NUMBER;setSingleLine(true)}
        panel.addView(label("نام دارو",14f,darkGreen,true));panel.addView(nameInput)
        panel.addView(label("هر چند ساعت یک‌بار؟",14f,darkGreen,true).apply{setPadding(0,dp(10),0,0)});panel.addView(intervalInput)
        panel.addView(label("اولین یادآوری پس از ثبت دارو، به‌اندازه همین فاصله تنظیم می‌شود.",12f,Color.GRAY).apply{setPadding(0,dp(8),0,0)})
        val dialog=AlertDialog.Builder(this).setTitle("افزودن داروی جدید").setView(panel).setNegativeButton("انصراف",null).setPositiveButton("ثبت دارو",null).create()
        dialog.setOnShowListener{dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener{
            val name=nameInput.text.toString().trim();val interval=intervalInput.text.toString().toIntOrNull()
            if(name.isEmpty()){nameInput.error="نام دارو را وارد کنید";return@setOnClickListener}
            if(interval==null||interval !in 1..168){intervalInput.error="فاصله را بین ۱ تا ۱۶۸ ساعت وارد کنید";return@setOnClickListener}
            val items=allPills();val id=(items.maxOfOrNull{it.id}?:0)+1
            val pill=Pill(id,name,interval,System.currentTimeMillis()+TimeUnit.HOURS.toMillis(interval.toLong()))
            items.add(pill);save(items);schedule(pill);renderList();Toast.makeText(this,"یادآور ثبت شد",Toast.LENGTH_SHORT).show();dialog.dismiss()
        }}
        dialog.show()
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
            text = lines.joinToString("\n"); textSize = 14f; setTextColor(ink)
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
            out.add(Pill(o.optInt("id"), o.optString("name"), interval, next))
        }
        return out
    }

    private fun save(items: List<Pill>) {
        val arr = JSONArray()
        items.forEach { p -> arr.put(JSONObject().put("id", p.id).put("name", p.name).put("intervalHours", p.intervalHours).put("nextAt", p.nextAt)) }
        prefs.edit().putString("items", arr.toString()).apply()
    }

    private fun renderList() {
        list.removeAllViews()
        val items=allPills().sortedBy{it.nextAt}
        if(items.isEmpty()){
            val empty=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;gravity=Gravity.CENTER;setPadding(dp(20),dp(34),dp(20),dp(34));background=rounded(Color.WHITE,18)}
            empty.addView(TextView(this).apply{text="💊";textSize=34f;gravity=Gravity.CENTER})
            empty.addView(label("هنوز دارویی ثبت نکرده‌ای",16f,darkGreen,true).apply{gravity=Gravity.CENTER;setPadding(0,dp(8),0,dp(4))})
            empty.addView(label("برای شروع، روی «افزودن دارو» بزن.",13f,Color.GRAY).apply{gravity=Gravity.CENTER})
            list.addView(empty)
        }
        items.forEach{p->
            val card=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(dp(14),dp(12),dp(14),dp(10));background=rounded(Color.WHITE,16);elevation=dp(2).toFloat()}
            val top=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL}
            top.addView(TextView(this).apply{text="💊";textSize=21f;gravity=Gravity.CENTER;background=rounded(paleGreen,12);setPadding(dp(8),dp(6),dp(8),dp(6))})
            top.addView(label(p.name,17f,darkGreen,true).apply{setPadding(dp(10),0,0,0)},LinearLayout.LayoutParams(0,-2,1f))
            top.addView(label("هر "+p.intervalHours+" ساعت",12f,green,true));card.addView(top)
            val date=SimpleDateFormat("EEEE  •  yyyy/MM/dd",Locale("fa")).format(Date(p.nextAt))
            val time=SimpleDateFormat("HH:mm",Locale.getDefault()).format(Date(p.nextAt))
            val row=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL;setPadding(dp(10),dp(9),dp(10),dp(9));background=rounded(Color.rgb(241,248,244),11)}
            row.addView(label("⏰  نوبت بعدی",12f,Color.DKGRAY))
            row.addView(label(time,17f,darkGreen,true).apply{gravity=Gravity.CENTER},LinearLayout.LayoutParams(0,-2,1f))
            row.addView(label(date,11f,Color.DKGRAY))
            card.addView(row,LinearLayout.LayoutParams(-1,-2).apply{topMargin=dp(10)})
            val actions=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL;gravity=Gravity.LEFT}
            actions.addView(styledButton("ویرایش"){editPill(p)})
            actions.addView(styledButton("حذف"){
                AlertDialog.Builder(this@MainActivity).setTitle("حذف یادآور").setMessage("یادآور "+p.name+" حذف شود؟").setNegativeButton("انصراف",null).setPositiveButton("حذف"){_,_->cancel(p.id);save(allPills().filterNot{it.id==p.id});renderList()}.show()
            })
            card.addView(actions);list.addView(card,LinearLayout.LayoutParams(-1,-2).apply{bottomMargin=dp(10)})
        }
    }

    private fun rounded(color:Int,radiusDp:Int):android.graphics.drawable.GradientDrawable =
        android.graphics.drawable.GradientDrawable().apply{setColor(color);cornerRadius=dp(radiusDp).toFloat()}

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
                val updated = allPills().map { if (it.id == p.id) Pill(p.id, newName, newInterval, System.currentTimeMillis() + TimeUnit.HOURS.toMillis(newInterval.toLong())) else it }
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

            val nextAt = System.currentTimeMillis() + TimeUnit.HOURS.toMillis(interval.toLong())
            item.put("nextAt", nextAt)
            prefs.edit().putString("items", arr.toString()).putString("dose_history", history.toString()).apply()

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
