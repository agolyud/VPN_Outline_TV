package app.android.outlinevpntv.domain

import app.android.outlinevpntv.data.model.ShadowSocksInfo
import app.android.outlinevpntv.data.remote.ParseUrlHiddify
import org.json.JSONArray
import org.json.JSONObject

/**
 * Builds a sing-box JSON configuration from a parsed Hiddify protocol config.
 * Compatible with sing-box v1.9+ / libbox.aar
 */
object SingBoxConfigBuilder {

    fun buildForShadowsocks(info: ShadowSocksInfo, customDns: String? = null): String {
        return JSONObject().apply {
            put("log", JSONObject().apply { put("level", "info") })
            put("dns", buildDns(customDns))
            put("inbounds", JSONArray().apply { put(buildTunInbound()) })
            put("outbounds", JSONArray().apply {
                put(JSONObject().apply {
                    put("type", "shadowsocks")
                    put("tag", "proxy")
                    put("server", info.host)
                    put("server_port", info.port)
                    put("method", info.method)
                    put("password", info.password)
                })
                put(JSONObject().apply { put("type", "direct"); put("tag", "direct") })
                put(JSONObject().apply { put("type", "block"); put("tag", "block") })
            })
            put("route", buildRoute())
        }.toString()
    }

    fun build(config: ParseUrlHiddify.Config, customDns: String? = null): String {
        return JSONObject().apply {
            put("log", JSONObject().apply {
                put("level", "info")
            })
            put("dns", buildDns(customDns))
            put("inbounds", JSONArray().apply {
                put(buildTunInbound())
            })
            put("outbounds", JSONArray().apply {
                put(buildProxyOutbound(config))
                put(JSONObject().apply { put("type", "direct"); put("tag", "direct") })
                put(JSONObject().apply { put("type", "block"); put("tag", "block") })
            })
            put("route", buildRoute())
        }.toString()
    }

    private fun buildDns(customDns: String?): JSONObject {
        val remoteDns = customDns ?: "8.8.8.8"
        return JSONObject().apply {
            put("servers", JSONArray().apply {
                // Основной DNS — через прокси по TCP (все протоколы поддерживают TCP, UDP может не работать)
                put(JSONObject().apply {
                    put("tag", "dns-remote")
                    put("address", "tcp://$remoteDns")
                    put("detour", "proxy")
                })
                // Прямой DNS — только для разрешения адресов самих outbound-серверов (избегаем петли)
                put(JSONObject().apply {
                    put("tag", "dns-direct")
                    put("address", "8.8.8.8")
                    put("detour", "direct")
                })
                put(JSONObject().apply {
                    put("tag", "dns-block")
                    put("address", "rcode://success")
                })
            })
            put("rules", JSONArray().apply {
                // Для разрешения адресов самих outbound-серверов — используем прямой DNS, чтобы избежать петли
                put(JSONObject().apply {
                    put("outbound", "any")
                    put("server", "dns-direct")
                })
            })
            put("final", "dns-remote")
            put("strategy", "prefer_ipv4")
        }
    }

    private fun buildTunInbound(): JSONObject {
        return JSONObject().apply {
            put("type", "tun")
            put("tag", "tun-in")
            put("address", JSONArray().apply {
                put("172.19.0.1/30")
                put("fdfe:dcba:9876::1/126")
            })
            put("mtu", 1500)
            put("auto_route", false)
            put("stack", "gvisor")
        }
    }

    private fun buildRoute(): JSONObject {
        return JSONObject().apply {
            put("rules", JSONArray().apply {
                put(JSONObject().apply {
                    put("action", "sniff")
                })
                put(JSONObject().apply {
                    put("protocol", "dns")
                    put("action", "hijack-dns")
                })
                put(JSONObject().apply {
                    put("network", "udp")
                    put("port", 443)
                    put("outbound", "block")
                })
                put(JSONObject().apply {
                    put("ip_is_private", true)
                    put("outbound", "direct")
                })
            })
            put("final", "proxy")
            put("auto_detect_interface", false)
        }
    }

    private fun buildProxyOutbound(config: ParseUrlHiddify.Config): JSONObject {
        return when (config) {
            is ParseUrlHiddify.Config.Vless -> buildVless(config)
            is ParseUrlHiddify.Config.Vmess -> buildVmess(config)
            is ParseUrlHiddify.Config.Trojan -> buildTrojan(config)
            is ParseUrlHiddify.Config.Hysteria2 -> buildHysteria2(config)
            is ParseUrlHiddify.Config.Tuic -> buildTuic(config)
        }
    }

    private fun buildVless(c: ParseUrlHiddify.Config.Vless): JSONObject {
        return JSONObject().apply {
            put("type", "vless")
            put("tag", "proxy")
            put("server", c.host)
            put("server_port", c.port)
            put("uuid", c.uuid)
            if (c.flow.isNotEmpty()) put("flow", c.flow)
            put("tls", buildVlessTls(c))
            if (c.transport.type != "tcp") {
                put("transport", buildTransport(c.transport))
            }
        }
    }

    private fun buildVlessTls(c: ParseUrlHiddify.Config.Vless): JSONObject {
        return JSONObject().apply {
            val enabled = c.security != "none"
            put("enabled", enabled)
            if (enabled) {
                put("server_name", c.sni)
                put("insecure", c.insecure)
                if (c.fingerprint.isNotEmpty()) {
                    put("utls", JSONObject().apply {
                        put("enabled", true)
                        put("fingerprint", c.fingerprint)
                    })
                }
                if (c.security == "reality" && c.publicKey.isNotEmpty()) {
                    put("reality", JSONObject().apply {
                        put("enabled", true)
                        put("public_key", c.publicKey)
                        put("short_id", c.shortId)
                    })
                }
            }
        }
    }

    private fun buildVmess(c: ParseUrlHiddify.Config.Vmess): JSONObject {
        return JSONObject().apply {
            put("type", "vmess")
            put("tag", "proxy")
            put("server", c.host)
            put("server_port", c.port)
            put("uuid", c.uuid)
            put("security", c.security)
            put("alter_id", c.alterId)
            if (c.tlsEnabled) {
                put("tls", JSONObject().apply {
                    put("enabled", true)
                    put("server_name", c.sni)
                })
            }
            if (c.transport.type != "tcp") {
                put("transport", buildTransport(c.transport))
            }
        }
    }

    private fun buildTrojan(c: ParseUrlHiddify.Config.Trojan): JSONObject {
        return JSONObject().apply {
            put("type", "trojan")
            put("tag", "proxy")
            put("server", c.host)
            put("server_port", c.port)
            put("password", c.password)
            put("tls", JSONObject().apply {
                put("enabled", true)
                put("server_name", c.sni)
                put("insecure", c.insecure)
            })
            if (c.transport.type != "tcp") {
                put("transport", buildTransport(c.transport))
            }
        }
    }

    private fun buildHysteria2(c: ParseUrlHiddify.Config.Hysteria2): JSONObject {
        return JSONObject().apply {
            put("type", "hysteria2")
            put("tag", "proxy")
            put("server", c.host)
            put("server_port", c.port)
            put("password", c.password)
            put("tls", JSONObject().apply {
                put("enabled", true)
                put("server_name", c.sni)
                put("insecure", c.insecure)
            })
        }
    }

    private fun buildTuic(c: ParseUrlHiddify.Config.Tuic): JSONObject {
        return JSONObject().apply {
            put("type", "tuic")
            put("tag", "proxy")
            put("server", c.host)
            put("server_port", c.port)
            put("uuid", c.uuid)
            put("password", c.password)
            put("congestion_control", c.congestionControl)
            put("tls", JSONObject().apply {
                put("enabled", true)
                put("server_name", c.sni)
                put("insecure", c.insecure)
                put("alpn", JSONArray().apply { c.alpn.forEach { put(it) } })
            })
        }
    }

    private fun buildTransport(t: ParseUrlHiddify.Config.Transport): JSONObject {
        return JSONObject().apply {
            put("type", t.type)
            when (t.type) {
                "ws" -> {
                    put("path", t.path.ifEmpty { "/" })
                    if (t.host.isNotEmpty()) {
                        put("headers", JSONObject().apply { put("Host", t.host) })
                    }
                }
                "grpc" -> {
                    put("service_name", t.serviceName.ifEmpty { t.path.trimStart('/') })
                }
                "http" -> {
                    put("path", t.path.ifEmpty { "/" })
                    if (t.host.isNotEmpty()) {
                        put("host", JSONArray().apply { put(t.host) })
                    }
                }
            }
        }
    }
}