package dev.openpad.controller

/** Simple reactive Zh/En localization helper. */
fun t(lang: String, zh: String, en: String): String = if (lang == "zh") zh else en
