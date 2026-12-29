package com.fernwallet.legacy.domain.action.settings

import com.fernwallet.base.legacy.SharedPrefs
import com.fernwallet.base.legacy.Theme
import com.fernwallet.data.db.dao.read.SettingsDao
import com.fernwallet.data.db.dao.write.WriteSettingsDao
import com.fernwallet.frp.action.FPAction
import com.fernwallet.legacy.datamodel.Settings
import javax.inject.Inject

class UpdateSettingsAct @Inject constructor(
    private val writeSettingsDao: WriteSettingsDao,
    private val settingsDao: SettingsDao,
    private val sharedPrefs: SharedPrefs,
) : FPAction<Settings, Settings>() {
    override suspend fun Settings.compose(): suspend () -> Settings = suspend {
        // Every theme choice is saved through here (greeting, menu, Appearance): remember which dark one it was.
        // The one being replaced counts too, so a choice made before this was recorded isn't lost.
        val replaced = settingsDao.findFirstOrNull()?.theme
        listOfNotNull(theme, replaced).firstOrNull { it == Theme.DARK || it == Theme.AMOLED_DARK }?.let {
            sharedPrefs.putBoolean(SharedPrefs.DARK_WAS_AMOLED, it == Theme.AMOLED_DARK)
        }
        writeSettingsDao.save(this.toEntity())
        this
    }
}
