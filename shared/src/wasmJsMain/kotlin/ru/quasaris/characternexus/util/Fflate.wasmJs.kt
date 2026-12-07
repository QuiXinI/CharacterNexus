@file:JsModule("fflate")
package ru.quasaris.characternexus.util

import kotlin.js.ExperimentalWasmJsInterop

@OptIn(ExperimentalWasmJsInterop::class)
external fun unzipSync(arr: JsAny): JsAny

@OptIn(ExperimentalWasmJsInterop::class)
external fun zipSync(obj: JsAny): JsAny
