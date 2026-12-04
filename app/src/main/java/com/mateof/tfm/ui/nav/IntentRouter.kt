package com.mateof.tfm.ui.nav

import android.net.Uri
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Hands what arrives from outside the app (files shared from other apps,
 * launcher shortcuts, the widget) to the navigation once it is ready.
 */
object IntentRouter {
    const val EXTRA_ROUTE = "com.mateof.tfm.ROUTE"

    private val _shared = MutableStateFlow<List<Uri>>(emptyList())
    val shared: StateFlow<List<Uri>> = _shared.asStateFlow()

    private val _route = MutableStateFlow<String?>(null)
    val route: StateFlow<String?> = _route.asStateFlow()

    fun share(uris: List<Uri>) { _shared.value = uris }
    fun consumeShared(): List<Uri> = _shared.value.also { _shared.value = emptyList() }

    fun open(route: String) { _route.value = route }
    fun consumeRoute(): String? = _route.value.also { _route.value = null }
}
