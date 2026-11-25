package br.com.socontatos

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract
import android.telecom.Call
import android.telecom.CallScreeningService

/**
 * Chamado pelo sistema Android a cada ligação recebida (o app não precisa ficar aberto
 * nem manter serviço rodando). Se o bloqueio estiver ligado e o número não estiver na
 * agenda, a ligação é recusada sem tocar. Ligações que você faz nunca são afetadas.
 */
class BlockerService : CallScreeningService() {

    override fun onScreenCall(details: Call.Details) {
        val prefs = Prefs(this)
        val incoming = details.callDirection == Call.Details.DIRECTION_INCOMING
        val number = details.handle?.schemeSpecificPart

        val block = incoming && prefs.enabled &&
            !isSavedContact(this, number) &&
            !prefs.isAllowed(number) &&                              // lista de liberados
            !(prefs.repeatPass && prefs.blockedRecently(number))     // ligou 2x em 3 min: deixa tocar

        val response = CallResponse.Builder()
        if (block) {
            response
                .setDisallowCall(true)
                .setRejectCall(true)
                .setSkipNotification(true)
                .setSkipCallLog(false) // continua aparecendo no histórico do telefone
            prefs.logBlocked(number)
        }
        respondToCall(details, response.build())
    }

    companion object {
        fun isSavedContact(context: Context, number: String?): Boolean {
            // Sem permissão da agenda não dá para conferir: deixa passar em vez de bloquear tudo.
            if (context.checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
                return true
            }
            if (number.isNullOrBlank()) return false // número oculto/privado
            val uri = Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(number))
            return try {
                context.contentResolver.query(uri, arrayOf(ContactsContract.PhoneLookup._ID), null, null, null)
                    ?.use { it.count > 0 } ?: true
            } catch (e: Exception) {
                true // em caso de erro, nunca bloquear por engano
            }
        }
    }
}
