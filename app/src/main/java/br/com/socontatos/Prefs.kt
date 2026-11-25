package br.com.socontatos

import android.content.Context

/** Estado mínimo salvo no aparelho: ligado/desligado, contador, últimas bloqueadas e liberados. */
class Prefs(context: Context) {
    private val sp = context.getSharedPreferences("socontatos", Context.MODE_PRIVATE)

    var enabled: Boolean
        get() = sp.getBoolean(KEY_ENABLED, false)
        set(v) = sp.edit().putBoolean(KEY_ENABLED, v).apply()

    /** "Ligou 2x, deixa passar": segunda ligação do mesmo número em poucos minutos toca normalmente. */
    var repeatPass: Boolean
        get() = sp.getBoolean(KEY_REPEAT, true)
        set(v) = sp.edit().putBoolean(KEY_REPEAT, v).apply()

    val blockedCount: Int get() = sp.getInt(KEY_COUNT, 0)

    /** Últimas bloqueadas, mais recente primeiro: pares (número, horário em ms). */
    val recent: List<Pair<String, Long>>
        get() = sp.getString(KEY_RECENT, "").orEmpty()
            .lines().filter { it.isNotBlank() }
            .mapNotNull { line ->
                val i = line.lastIndexOf('|')
                if (i < 0) null else line.substring(0, i) to (line.substring(i + 1).toLongOrNull() ?: 0L)
            }

    fun logBlocked(number: String?) {
        val entry = "${number?.takeIf { it.isNotBlank() } ?: HIDDEN}|${System.currentTimeMillis()}"
        val list = (listOf(entry) + sp.getString(KEY_RECENT, "").orEmpty().lines().filter { it.isNotBlank() })
            .take(MAX_RECENT)
        sp.edit()
            .putInt(KEY_COUNT, blockedCount + 1)
            .putString(KEY_RECENT, list.joinToString("\n"))
            .apply()
    }

    /** Este número foi bloqueado há menos de [REPEAT_WINDOW_MS]? (número oculto nunca conta) */
    fun blockedRecently(number: String?, now: Long = System.currentTimeMillis()): Boolean {
        if (number.isNullOrBlank()) return false
        return recent.any { (n, t) -> now - t in 0..REPEAT_WINDOW_MS && samePhone(n, number) }
    }

    /* ------------------------- lista de liberados ------------------------- */

    val allowed: List<String>
        get() = sp.getString(KEY_ALLOWED, "").orEmpty().lines().filter { it.isNotBlank() }

    fun isAllowed(number: String?): Boolean =
        !number.isNullOrBlank() && allowed.any { samePhone(it, number) }

    /** Retorna false se o número for curto demais para ser um telefone. */
    fun allow(number: String): Boolean {
        val clean = number.trim()
        if (digits(clean).length < MIN_DIGITS) return false
        if (isAllowed(clean)) return true
        sp.edit().putString(KEY_ALLOWED, (allowed + clean).joinToString("\n")).apply()
        return true
    }

    fun disallow(number: String) {
        sp.edit().putString(KEY_ALLOWED, allowed.filterNot { it == number }.joinToString("\n")).apply()
    }

    /** Avisa a tela quando o serviço registra um bloqueio com o app aberto. */
    fun listen(l: android.content.SharedPreferences.OnSharedPreferenceChangeListener) =
        sp.registerOnSharedPreferenceChangeListener(l)

    fun unlisten(l: android.content.SharedPreferences.OnSharedPreferenceChangeListener) =
        sp.unregisterOnSharedPreferenceChangeListener(l)

    fun clearHistory() {
        sp.edit().putInt(KEY_COUNT, 0).remove(KEY_RECENT).apply()
    }

    companion object {
        const val HIDDEN = "Número oculto"
        const val REPEAT_WINDOW_MS = 3 * 60 * 1000L
        private const val MIN_DIGITS = 8
        private const val KEY_ENABLED = "enabled"
        private const val KEY_REPEAT = "repeat_pass"
        private const val KEY_COUNT = "count"
        private const val KEY_RECENT = "recent"
        private const val KEY_ALLOWED = "allowed"
        private const val MAX_RECENT = 20

        private fun digits(s: String) = s.filter(Char::isDigit)

        /**
         * Mesmo telefone escrito de jeitos diferentes: "+55 11 98765-4321", "011987654321"
         * e "987654321" batem. Compara pelo final, exigindo pelo menos 8 dígitos.
         */
        fun samePhone(a: String, b: String): Boolean {
            val x = digits(a).trimStart('0')
            val y = digits(b).trimStart('0')
            if (x.length < MIN_DIGITS || y.length < MIN_DIGITS) return false
            return x.endsWith(y) || y.endsWith(x)
        }
    }
}
