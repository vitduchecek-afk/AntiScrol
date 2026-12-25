package cz.antiscrol.shorts

import android.app.admin.DeviceAdminReceiver
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.Settings
import cz.antiscrol.shorts.guard.ShortsService

/**
 * Android does not uninstall, stop or clear an app that administers the device. That is all it is
 * used for: res/xml/lock_admin.xml asks for no powers. It is given up as soon as the lock ends.
 */
class LockAdmin : DeviceAdminReceiver() {
    override fun onDisableRequested(context: Context, intent: Intent): CharSequence? =
        if (Locks(context).left() > 0) "Zámek AntiScrolu ještě běží." else null

    companion object {
        private fun manager(context: Context) = context.getSystemService(DevicePolicyManager::class.java)
        private fun name(context: Context) = ComponentName(context, LockAdmin::class.java)

        fun isOn(context: Context) = manager(context)?.isAdminActive(name(context)) == true

        /** The system asks the user itself. */
        fun request(context: Context): Intent = Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN)
            .putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, name(context))
            .putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION, context.getString(R.string.admin_description))

        fun release(context: Context) {
            if (isOn(context)) runCatching { manager(context)?.removeActiveAdmin(name(context)) }
        }

        /** A shortcut, such as holding both volume keys, that would switch the guard off. */
        fun hasShortcut(context: Context): Boolean {
            val service = ComponentName(context, ShortsService::class.java)
            return listOf("accessibility_shortcut_target_service", "accessibility_button_targets", "accessibility_qs_targets").any { key ->
                // Some of these are not told to apps in some versions of Android.
                runCatching { Settings.Secure.getString(context.contentResolver, key) }.getOrNull().orEmpty()
                    .split(':').any { ComponentName.unflattenFromString(it) == service }
            }
        }
    }
}
