package app.android.outlinevpntv.data.model

data class HiddifyServerUi(
    val url: String,
    val host: String,
    val protocolLabel: String,
    val pingMs: Long
) {
    val isReachable: Boolean get() = pingMs != Long.MAX_VALUE
    val pingDisplay: String get() = if (isReachable) "${pingMs} ms" else "—"
}
