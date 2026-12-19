package com.fernwallet.legacy.domain.action.settings

import com.fernwallet.data.db.dao.write.WriteSettingsDao
import com.fernwallet.frp.action.FPAction
import com.fernwallet.legacy.datamodel.Settings
import javax.inject.Inject

class UpdateSettingsAct @Inject constructor(
    private val writeSettingsDao: WriteSettingsDao
) : FPAction<Settings, Settings>() {
    override suspend fun Settings.compose(): suspend () -> Settings = suspend {
        writeSettingsDao.save(this.toEntity())
        this
    }
}
