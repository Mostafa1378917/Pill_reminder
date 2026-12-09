package ir.mostafa.pillreminder

import android.Manifest
import android.app.*
import android.content.*
import android.content.pm.PackageManager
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
import java.util.Calendar

data class Pill(val id: Int, val name: String, val hour: Int, val minute: Int)

class MainActivity : Activity() {
    private val prefs by lazy { getSharedPreferences("pill_data", MODE_PRIVATE) }
    private lateinit var list: LinearLayout
    private lateinit var nameInput: EditText
    private var selectedHour = 9
    private var selectedMinute = 0
    private var selectedSoundUri: String? = null
    private lateinit var soundButton: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 22)
        selectedSoundUri = prefs.getString("alarm_sound_uri", null)
        createChannel()
        showUi()
    }

    private fun showUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(22, 24, 22, 20)
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setBackgroundColor(0xFFF6F7FB.toInt())
        }
        root.addView(TextView(this).apply {
            text = "یادآور دارو"; textSize = 26f; gravity = Gravity.CENTER
            setTextColor(0xFF17324D.toInt()); setPadding(0, 8, 0, 18)
        })
        root.addView(TextView(this).apply { text = "نام دارو"; textSize = 16f; setTextColor(0xFF263238.toInt()) })
        nameInput = EditText(this).apply {
            hint = "مثلاً: قرص ویتامین"; textSize = 16f; setSingleLine(true)
            setPadding(12, 8, 12, 8); setBackgroundColor(0xFFFFFFFF.toInt())
        }
        root.addView(nameInput, LinearLayout.LayoutParams(-1, -2).apply { topMargin = 6; bottomMargin = 14 })
        val timeButton = Button(this).apply {
            text = "انتخاب ساعت: 09:00"
            setOnClickListener {
                TimePickerDialog(this@MainActivity, { _, h, m ->
                    selectedHour = h; selectedMinute = m
                    text = "ساعت انتخاب‌شده: %02d:%02d".format(h, m)
                }, selectedHour, selectedMinute, true).show()
            }
        }
        root.addView(timeButton)
        soundButton = Button(this).apply {
            text = selectedSoundLabel()
            setOnClickListener {
                val picker = Intent(RingtoneManager.ACTION_RINGTONE_PICKER).apply {
                    putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALARM)
                    putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, "انتخاب صدای زنگ یادآور")
                    putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
                    putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
                    selectedSoundUri?.let { putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, Uri.parse(it)) }
                }
                startActivityForResult(picker, 41)
            }
        }
        root.addView(soundButton)
        root.addView(Button(this).apply {
            text = "＋ افزودن یادآور"; setOnClickListener { addPill() }
        }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = 10; bottomMargin = 18 })
        root.addView(TextView(this).apply { text = "یادآورهای ثبت‌شده"; textSize = 18f; setTextColor(0xFF17324D.toInt()) })
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(ScrollView(this).apply { addView(list) }, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
        renderList()
    }

    private fun selectedSoundLabel(): String {
        return if (selectedSoundUri == null) "صدای هشدار: پیش‌فرض گوشی (برای تغییر لمس کن)"
        else "صدای هشدار انتخاب‌شده (برای تغییر لمس کن)"
    }

    @Deprecated("Deprecated in Android API; retained for compatibility")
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
            out.add(Pill(o.optInt("id"), o.optString("name"), o.optInt("hour"), o.optInt("minute")))
        }
        return out
    }

    private fun save(items: List<Pill>) {
        val arr = JSONArray()
        items.forEach { p -> arr.put(JSONObject().put("id", p.id).put("name", p.name).put("hour", p.hour).put("minute", p.minute)) }
        prefs.edit().putString("items", arr.toString()).apply()
    }

    private fun addPill() {
        val name = nameInput.text.toString().trim()
        if (name.isEmpty()) { nameInput.error = "نام دارو را وارد کنید"; return }
        val items = allPills()
        val pill = Pill((items.maxOfOrNull { it.id } ?: 0) + 1, name, selectedHour, selectedMinute)
        items.add(pill); save(items); schedule(pill); nameInput.text.clear(); renderList()
        Toast.makeText(this, "یادآور ثبت شد", Toast.LENGTH_SHORT).show()
    }

    private fun renderList() {
        list.removeAllViews()
        val items = allPills()
        if (items.isEmpty()) list.addView(TextView(this).apply { text = "هنوز یادآوری ثبت نکرده‌اید."; textSize = 15f; setPadding(8, 18, 8, 18) })
        items.forEach { p ->
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(12, 8, 12, 8); setBackgroundColor(0xFFFFFFFF.toInt()) }
            row.addView(TextView(this).apply {
                text = p.name + "\n" + "%02d:%02d — هر روز".format(p.hour, p.minute)
                textSize = 16f; setTextColor(0xFF263238.toInt())
            }, LinearLayout.LayoutParams(0, -2, 1f))
            row.addView(Button(this).apply {
                text = "حذف"
                setOnClickListener { cancel(p.id); save(allPills().filterNot { it.id == p.id }); renderList() }
            })
            list.addView(row, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = 8 })
        }
    }

    private fun schedule(p: Pill) {
        val alarm = getSystemService(ALARM_SERVICE) as AlarmManager
        val intent = Intent(this, ReminderReceiver::class.java).putExtra("id", p.id).putExtra("name", p.name)
        val pi = PendingIntent.getBroadcast(this, p.id, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, p.hour); set(Calendar.MINUTE, p.minute); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            if (timeInMillis <= System.currentTimeMillis()) add(Calendar.DAY_OF_YEAR, 1)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !alarm.canScheduleExactAlarms())
            alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, cal.timeInMillis, pi)
        else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M)
            alarm.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, cal.timeInMillis, pi)
        else alarm.setExact(AlarmManager.RTC_WAKEUP, cal.timeInMillis, pi)
    }

    private fun cancel(id: Int) {
        val pi = PendingIntent.getBroadcast(this, id, Intent(this, ReminderReceiver::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        (getSystemService(ALARM_SERVICE) as AlarmManager).cancel(pi)
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val manager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
            val alertChannel = NotificationChannel("pill_alarm_alerts_v2", "هشدارهای دارو", NotificationManager.IMPORTANCE_HIGH)
            alertChannel.description = "اعلان زمان مصرف دارو همراه با زنگ انتخابی"
            alertChannel.setSound(null, null)
            manager.createNotificationChannel(alertChannel)
            val serviceChannel = NotificationChannel("pill_alarm_playback", "صدای هشدار فعال", NotificationManager.IMPORTANCE_LOW)
            serviceChannel.setSound(null, null)
            manager.createNotificationChannel(serviceChannel)
        }
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getIntExtra("id", 0)
        val name = intent.getStringExtra("name") ?: "دارو"
        // Separate visible notification; alarm audio is handled by the foreground service.
        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val reminderChannelId = "pill_reminder_visual_v3"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                reminderChannelId,
                "اعلان زمان مصرف دارو",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "نمایش اعلان هنگام رسیدن زمان مصرف دارو"
                enableVibration(true)
                setSound(null, null)
            }
            notificationManager.createNotificationChannel(channel)
        }
        val openApp = PendingIntent.getActivity(
            context, 30000 + id,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val reminderBuilder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(context, reminderChannelId)
        } else {
            Notification.Builder(context).setPriority(Notification.PRIORITY_HIGH)
                .setDefaults(Notification.DEFAULT_VIBRATE)
        }
        reminderBuilder
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("زمان مصرف دارو")
            .setContentText("زمان مصرف $name است")
            .setContentIntent(openApp)
            .setAutoCancel(false)
            .setCategory(Notification.CATEGORY_REMINDER)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
        notificationManager.notify(30000 + id, reminderBuilder.build())

        val serviceIntent = Intent(context, AlarmSoundService::class.java).apply {
            action = AlarmSoundService.ACTION_START
            putExtra("id", id)
            putExtra("name", name)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) context.startForegroundService(serviceIntent)
        else context.startService(serviceIntent)

        val prefs = context.getSharedPreferences("pill_data", Context.MODE_PRIVATE)
        val arr = try { JSONArray(prefs.getString("items", "[]")) } catch (_: Exception) { JSONArray() }
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            if (o.optInt("id") == id) {
                val next = Intent(context, ReminderReceiver::class.java).putExtra("id", id).putExtra("name", name)
                val pi = PendingIntent.getBroadcast(context, id, next, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
                val cal = Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, o.optInt("hour")); set(Calendar.MINUTE, o.optInt("minute")); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0); add(Calendar.DAY_OF_YEAR, 1) }
                val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !am.canScheduleExactAlarms()) am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, cal.timeInMillis, pi)
                else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, cal.timeInMillis, pi)
                else am.setExact(AlarmManager.RTC_WAKEUP, cal.timeInMillis, pi)
                break
            }
        }
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        val prefs = context.getSharedPreferences("pill_data", Context.MODE_PRIVATE)
        val arr = try { JSONArray(prefs.getString("items", "[]")) } catch (_: Exception) { JSONArray() }
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val id = o.optInt("id")
            val alarm = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            val alarmIntent = Intent(context, ReminderReceiver::class.java).putExtra("id", id).putExtra("name", o.optString("name"))
            val pi = PendingIntent.getBroadcast(context, id, alarmIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val cal = Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, o.optInt("hour")); set(Calendar.MINUTE, o.optInt("minute")); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0); if (timeInMillis <= System.currentTimeMillis()) add(Calendar.DAY_OF_YEAR, 1) }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !alarm.canScheduleExactAlarms()) alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, cal.timeInMillis, pi)
            else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) alarm.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, cal.timeInMillis, pi)
            else alarm.setExact(AlarmManager.RTC_WAKEUP, cal.timeInMillis, pi)
        }
    }
}


class AlarmSoundService : android.app.Service() {
    private var ringtone: Ringtone? = null

    override fun onBind(intent: Intent?): android.os.IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopAlarm()
            return START_NOT_STICKY
        }
        val name = intent?.getStringExtra("name") ?: "دارو"
        createServiceChannel()
        val stopIntent = Intent(this, AlarmSoundService::class.java).setAction(ACTION_STOP)
        val stopPending = PendingIntent.getService(this, 9001, stopIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val builder = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(this, "pill_alarm_playback") else Notification.Builder(this)
        builder.setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("زمان مصرف دارو")
            .setContentText("زمان مصرف " + name + " است")
            .setOngoing(true)
            .addAction(android.R.drawable.ic_media_pause, "توقف زنگ", stopPending)
        if (Build.VERSION.SDK_INT >= 29) startForeground(9001, builder.build(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        else startForeground(9001, builder.build())
        playSelectedSound()
        return START_NOT_STICKY
    }

    private fun createServiceChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val channel = NotificationChannel("pill_alarm_playback", "صدای هشدار فعال", NotificationManager.IMPORTANCE_LOW)
            channel.setSound(null, null)
            (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).createNotificationChannel(channel)
        }
    }

    private fun playSelectedSound() {
        try {
            ringtone?.stop()
            val saved = getSharedPreferences("pill_data", MODE_PRIVATE).getString("alarm_sound_uri", null)
            val uri = saved?.let { Uri.parse(it) } ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ringtone = RingtoneManager.getRingtone(this, uri)
                ?: RingtoneManager.getRingtone(this, RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION))
            ringtone?.audioAttributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
            if (Build.VERSION.SDK_INT >= 28) ringtone?.isLooping = true
            ringtone?.play()
        } catch (_: Exception) { }
    }

    private fun stopAlarm() {
        ringtone?.stop()
        ringtone = null
        if (Build.VERSION.SDK_INT >= 24) stopForeground(STOP_FOREGROUND_REMOVE) else stopForeground(true)
        stopSelf()
    }

    override fun onDestroy() {
        ringtone?.stop()
        ringtone = null
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "ir.mostafa.pillreminder.START_ALARM"
        const val ACTION_STOP = "ir.mostafa.pillreminder.STOP_ALARM"
    }
}
