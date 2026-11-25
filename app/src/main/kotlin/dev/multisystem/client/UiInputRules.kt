package dev.multisystem.client

internal object UiInputRules {
    fun filterSlot(value: String): String = buildString {
        var count = 0
        value.codePoints().forEach { codePoint ->
            val type = Character.getType(codePoint)
            val allowed = Character.isLetterOrDigit(codePoint) || codePoint == '_'.code ||
                type == Character.NON_SPACING_MARK.toInt() ||
                type == Character.COMBINING_SPACING_MARK.toInt() ||
                type == Character.ENCLOSING_MARK.toInt()
            if (allowed && count < 48) {
                appendCodePoint(codePoint)
                count++
            }
        }
    }

    fun userdataBytes(value: String): Long? {
        val size = value.toDoubleOrNull() ?: return null
        if (!size.isFinite() || size !in 1.0..64.0) return null
        return ((size * 1073741824.0).toLong() / 512L) * 512L
    }
}
