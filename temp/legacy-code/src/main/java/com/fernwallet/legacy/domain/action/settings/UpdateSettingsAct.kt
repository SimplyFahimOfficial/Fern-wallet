package com.fernwallet.legacy.domain.action.settings

import com.fernwallet.base.legacy.SharedPrefs
import com.fernwallet.base.legacy.Theme
import com.fernwallet.data.db.dao.write.WriteSettingsDao
import com.fernwallet.frp.action.FPAction
import com.fernwallet.legacy.datamodel.Settings
import javax.inject.Inject

class UpdateSettingsAct @Inject constructor(
    private val writeSettingsDao: WriteSettingsDao,
    private val sharedPrefs: SharedPrefs,
) : FPAction<Settings, Settings>() {
    override suspend fun Settings.compose(): suspend () -> Settings = suspend {
        writeSettingsDao.save(this.toEntity())
        // Every theme choice is saved through here (greeting, menu, Appearance): remember which dark one it was.
        if (theme == Theme.DARK || theme == Theme.AMOLED_DARK) {
            sharedPrefs.putBoolean(SharedPrefs.DARK_WAS_AMOLED, theme == Theme.AMOLED_DARK)
        }
        this
    }
}
