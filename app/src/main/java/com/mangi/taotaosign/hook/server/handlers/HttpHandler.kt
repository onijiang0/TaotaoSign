package com.mangi.taotaosign.hook.server.handlers

import fi.iki.elonen.NanoHTTPD.IHTTPSession
import fi.iki.elonen.NanoHTTPD.Response

interface HttpHandler {
    fun handle(session: IHTTPSession, body: String? = null): Response
}