/*
 * Copyright (c) Kuba Szczodrzyński 2021-5-26.
 */

package pl.szczodrzynski.edziennik.data.db.migration

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

class Migration93 : Migration(92, 93) {
    override fun migrate(db: SupportSQLiteDatabase) {
        // notifications - long text
        db.execSQL("ALTER TABLE notifications ADD COLUMN textLong TEXT DEFAULT NULL;")
    }
}
