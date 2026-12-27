package app.android.outlinevpntv.data.model

enum class VpnProtocol {
    SHADOWSOCKS, HIDDIFY_SUB, VLESS, VMESS, TROJAN, HYSTERIA2, TUIC;

    companion object {
        fun fromUrl(url: String): VpnProtocol? = when {
            url.startsWith("ss://") || url.startsWith("ssconf://") -> SHADOWSOCKS
            // Hiddify-подписка: https/http URL с fragment (#name) или без Outline-специфики
            url.startsWith("https://") || url.startsWith("http://") -> {
                if (isOutlineUrl(url)) SHADOWSOCKS else HIDDIFY_SUB
            }
            url.startsWith("vless://") -> VLESS
            url.startsWith("vmess://") -> VMESS
            url.startsWith("trojan://") -> TROJAN
            url.startsWith("hysteria2://") || url.startsWith("hy2://") -> HYSTERIA2
            url.startsWith("tuic://") -> TUIC
            else -> null
        }

        // Outline-ссылки содержат параметры Shadowsocks в fragment или query
        private fun isOutlineUrl(url: String): Boolean {
            val lower = url.lowercase()
            return lower.contains("outline") ||
                lower.contains("ssconf") ||
                lower.contains("api.oui") ||
                lower.contains("shadowsocks")
        }

        fun isHiddifyUrl(url: String): Boolean =
            fromUrl(url).let { it != null && it != SHADOWSOCKS }

        // Возвращает true если это Hiddify-подписка (нужно фетчить)
        fun isHiddifySubscription(url: String): Boolean =
            fromUrl(url.trim()) == HIDDIFY_SUB

        // Поддерживает одиночный URL и многострочный ввод
        fun isHiddify(input: String): Boolean =
            input.lines().any { isHiddifyUrl(it.trim()) } ||
                isHiddifySubscription(input.trim())
    }
}