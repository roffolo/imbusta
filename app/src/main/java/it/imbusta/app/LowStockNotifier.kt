package it.imbusta.app

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import it.imbusta.app.data.FormatStatus

object LowStockNotifier {
    private const val CHANNEL = "sotto-soglia"

    fun allowed(context: Context): Boolean =
        (Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(
            context, Manifest.permission.POST_NOTIFICATIONS,
        ) == PackageManager.PERMISSION_GRANTED) &&
            NotificationManagerCompat.from(context).areNotificationsEnabled()

    /** Gli avvisi già mostrati parlano di sleeves che non ci sono più. */
    fun clear(context: Context) = NotificationManagerCompat.from(context).cancelAll()

    fun show(context: Context, status: FormatStatus) {
        if (!allowed(context)) return
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, "Sleeves sotto soglia", NotificationManager.IMPORTANCE_DEFAULT),
        )
        val note = status.brandNote
        val text = when {
            note != null -> note + if (status.packsToBuy > 0) ", compra ${status.packsToBuy} pack" else ""
            status.free < 0 -> "Ne mancano ${(-status.free).it()}, compra ${status.packsToBuy} pack"
            status.free == 0 -> "Sleeves finite" + if (status.packsToBuy > 0) ", compra ${status.packsToBuy} pack" else ""
            else -> "Libere: ${status.free.it()}, soglia ${status.threshold.it()}"
        }
        val open = PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
        )
        manager.notify(
            status.id, 1,
            NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_notification)
                .setColor(0xFF0F5C4C.toInt())
                .setContentTitle("Sleeves ${status.format.name}")
                .setContentText(text)
                .setContentIntent(open)
                .setAutoCancel(true)
                .build(),
        )
    }
}
