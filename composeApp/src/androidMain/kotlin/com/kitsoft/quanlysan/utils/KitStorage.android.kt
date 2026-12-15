package com.kitsoft.quanlysan.utils

import android.content.Context
import android.content.SharedPreferences

actual object KitStorage {
    var appContext: Context? = null
        private set

    private var prefs: SharedPreferences? = null
    private val memoryFallback = mutableMapOf<String, String>()

    fun init(context: Context) {
        appContext = context.applicationContext
        if (prefs == null) {
            prefs = context.applicationContext.getSharedPreferences("quan_ly_san_prefs", Context.MODE_PRIVATE)
        }
    }

    actual fun getString(key: String, default: String): String {
        return prefs?.getString(key, default) ?: memoryFallback[key] ?: default
    }

    actual fun putString(key: String, value: String) {
        memoryFallback[key] = value
        prefs?.edit()?.putString(key, value)?.apply()
    }

    actual fun getInt(key: String, default: Int): Int {
        return prefs?.getInt(key, default) ?: memoryFallback[key]?.toIntOrNull() ?: default
    }

    actual fun putInt(key: String, value: Int) {
        memoryFallback[key] = value.toString()
        prefs?.edit()?.putInt(key, value)?.apply()
    }

    actual fun getBoolean(key: String, default: Boolean): Boolean {
        return prefs?.getBoolean(key, default) ?: memoryFallback[key]?.toBooleanStrictOrNull() ?: default
    }

    actual fun putBoolean(key: String, value: Boolean) {
        memoryFallback[key] = value.toString()
        prefs?.edit()?.putBoolean(key, value)?.apply()
    }
}
