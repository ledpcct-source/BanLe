package com.kitsoft.quanlysan.utils

import platform.Foundation.NSUserDefaults

actual object KitStorage {
    actual fun getString(key: String, default: String): String {
        return NSUserDefaults.standardUserDefaults.stringForKey(key) ?: default
    }

    actual fun putString(key: String, value: String) {
        NSUserDefaults.standardUserDefaults.setObject(value, forKey = key)
    }

    actual fun getInt(key: String, default: Int): Int {
        val ud = NSUserDefaults.standardUserDefaults
        return if (ud.objectForKey(key) != null) ud.integerForKey(key).toInt() else default
    }

    actual fun putInt(key: String, value: Int) {
        NSUserDefaults.standardUserDefaults.setInteger(value.toLong(), forKey = key)
    }

    actual fun getBoolean(key: String, default: Boolean): Boolean {
        val ud = NSUserDefaults.standardUserDefaults
        return if (ud.objectForKey(key) != null) ud.boolForKey(key) else default
    }

    actual fun putBoolean(key: String, value: Boolean) {
        NSUserDefaults.standardUserDefaults.setBool(value, forKey = key)
    }
}
