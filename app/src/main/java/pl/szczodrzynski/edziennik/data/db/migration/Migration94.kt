/*
 * Copyright (c) Kuba Szczodrzyński 2021-10-1.
 */

package pl.szczodrzynski.edziennik.data.db.migration

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import pl.szczodrzynski.edziennik.data.db.entity.Event
import pl.szczodrzynski.edziennik.data.enums.LoginType

class Migration94 : Migration(93, 94) {
    override fun migrate(db: SupportSQLiteDatabase) {
        // events - is downloaded flag

        // get all profiles using Mobidziennik
        db.execSQL("CREATE TABLE _94_ids (id INTEGER NOT NULL);")
        db.execSQL("INSERT INTO _94_ids SELECT profileId FROM profiles JOIN loginStores USING(loginStoreId) WHERE loginStores.loginStoreType = ${LoginType.MOBIDZIENNIK};")

        db.execSQL("ALTER TABLE events ADD COLUMN eventIsDownloaded INT NOT NULL DEFAULT 1;")
        // set isDownloaded = 0 for information events in Mobidziennik
        db.execSQL("UPDATE events SET eventIsDownloaded = 0 WHERE profileId IN (SELECT id FROM _94_ids) AND eventType = ${Event.TYPE_INFORMATION};")

        db.execSQL("DROP TABLE _94_ids;")
    }
}
