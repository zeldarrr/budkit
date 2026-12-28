/*
    LibrePods - AirPods liberated from Apple’s ecosystem
    Copyright (C) 2025 LibrePods contributors

    This program is free software: you can redistribute it and/or modify
    it under the terms of the GNU General Public License as published by
    the Free Software Foundation, either version 3 of the License, or
    any later version.

    This program is distributed in the hope that it will be useful,
    but WITHOUT ANY WARRANTY; without even the implied warranty of
    MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
    GNU General Public License for more details.

    You should have received a copy of the GNU General Public License
    along with this program.  If not, see <https://www.gnu.org/licenses/>.
*/

package me.kavishdevar.librepods.repair

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle

/** Shows nothing: it only opens the window that is needed. Android doesn't let notifications do it another way. */
class RepairActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Need.entries.find { it.name == intent.getStringExtra(EXTRA_NEED) }?.let { Repairs.open(this, it) }
        finish()
    }

    companion object {
        private const val EXTRA_NEED = "need"

        fun intent(context: Context, need: Need): Intent = Intent(context, RepairActivity::class.java)
            .putExtra(EXTRA_NEED, need.name)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
}
