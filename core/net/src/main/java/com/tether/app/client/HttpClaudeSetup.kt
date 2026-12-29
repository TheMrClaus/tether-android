package com.tether.app.client

import okhttp3.OkHttpClient

class HttpClaudeSetup(http: OkHttpClient, authority: () -> FilesAuthority) : ClaudeSetupApi by ClaudeSetupApi.Unavailable
