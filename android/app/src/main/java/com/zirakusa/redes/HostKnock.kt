package com.zirakusa.redes

import com.zirakusa.redes.data.HostAnswer
import com.zirakusa.redes.data.Hosts
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.InetAddress

/**
 * «Latencia de red» › a host the person typed on the phone (never one the AI sends: MCP only reads them). Its name is
 * looked up with the phone's DNS and then it gets a short TCP knock (443, else 80) with no data: the time until it
 * answered, open or refused. Only while that page is open.
 */
object HostKnock {
    suspend fun answer(name: String): HostAnswer = withContext(Dispatchers.IO) {
        val host = Hosts.clean(name) ?: return@withContext HostAnswer(null, null)
        val a = runCatching { InetAddress.getAllByName(host).firstOrNull() }.getOrNull() ?: return@withContext HostAnswer(null, null)
        HostAnswer(a.hostAddress, Local.knock(a, 443, 2_000) ?: Local.knock(a, 80, 1_000))
    }
}
