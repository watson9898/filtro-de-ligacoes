package br.com.socontatos

import android.Manifest
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.app.role.RoleManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

/**
 * Botão na barra rápida (puxar a barra de notificações): liga/desliga o filtro sem abrir o app.
 * Se ainda faltar permissão, abre o app para o usuário concluir a configuração.
 */
class ToggleTile : TileService() {

    override fun onStartListening() = render()

    override fun onClick() {
        val prefs = Prefs(this)
        if (!prefs.enabled && !ready(this)) {
            openApp()
            return
        }
        prefs.enabled = !prefs.enabled
        render()
    }

    private fun render() {
        val tile = qsTile ?: return
        val on = Prefs(this).enabled && ready(this)
        tile.state = if (on) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = if (on) "Ligado" else "Desligado"
        }
        tile.updateTile()
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    private fun openApp() {
        val intent = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startActivityAndCollapse(
                PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE)
            )
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }

    companion object {
        fun ready(context: Context): Boolean =
            context.checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED &&
                context.getSystemService(RoleManager::class.java).isRoleHeld(RoleManager.ROLE_CALL_SCREENING)

        /** Pede ao sistema para redesenhar o botão quando o estado muda pelo app. */
        fun refresh(context: Context) =
            requestListeningState(context, ComponentName(context, ToggleTile::class.java))
    }
}
