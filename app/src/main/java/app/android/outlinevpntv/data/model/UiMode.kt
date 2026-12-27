package app.android.outlinevpntv.data.model

enum class UiMode {
    AUTO,        // Определять автоматически по системе
    TELEVISION,  // Всегда TV (показывать QR для сканирования)
    MOBILE       // Всегда мобилка (открывать камеру для сканирования)
}
