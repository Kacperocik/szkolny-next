/*
 * Copyright (c) Kacper Ziubryniewicz 2020-1-25
 */

package pl.szczodrzynski.edziennik.data.db.migration

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

class Migration73 : Migration(72, 73) {
    override fun migrate(db: SupportSQLiteDatabase) { // Mark as seen all lucky number metadata.
        db.execSQL("UPDATE metadata SET seen=1 WHERE thingType=10")
        db.execSQL("DROP TABLE lessons")
        db.execSQL("DROP TABLE lessonChanges")
    }
}
