// SPDX-License-Identifier: LicenseRef-AGPL-3.0-only-OpenSSL

package com.metallic.chiaki.main

import android.content.Context
import android.util.Base64
import com.metallic.chiaki.common.Preferences
import com.metallic.chiaki.lib.ConnectInfo

/** Remembers the console that was connected last, so the next app start can go straight to it. */
class AutoConnectStore(private val context: Context)
{
	private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

	fun save(info: ConnectInfo)
	{
		prefs.edit()
			.putBoolean(KEY_PS5, info.ps5)
			.putString(KEY_HOST, info.host)
			.putString(KEY_REGIST_KEY, Base64.encodeToString(info.registKey, Base64.NO_WRAP))
			.putString(KEY_MORNING, Base64.encodeToString(info.morning, Base64.NO_WRAP))
			.apply()
	}

	// Returns the saved console, or null if nothing was connected yet (then the normal start screen shows)
	fun load(): ConnectInfo?
	{
		val host = prefs.getString(KEY_HOST, null) ?: return null
		val registKey = prefs.getString(KEY_REGIST_KEY, null) ?: return null
		val morning = prefs.getString(KEY_MORNING, null) ?: return null
		return try
		{
			ConnectInfo(
				prefs.getBoolean(KEY_PS5, true),
				host,
				Base64.decode(registKey, Base64.NO_WRAP),
				Base64.decode(morning, Base64.NO_WRAP),
				Preferences(context).videoProfile
			)
		}
		catch(e: IllegalArgumentException)
		{
			null
		}
	}

	companion object
	{
		private const val PREFS_NAME = "auto_connect"
		private const val KEY_PS5 = "ps5"
		private const val KEY_HOST = "host"
		private const val KEY_REGIST_KEY = "regist_key"
		private const val KEY_MORNING = "morning"
	}
}
