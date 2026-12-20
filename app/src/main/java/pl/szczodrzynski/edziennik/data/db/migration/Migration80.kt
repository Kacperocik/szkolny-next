/*
 * Copyright (c) Kuba Szczodrzyński 2020-3-27.
 */

package pl.szczodrzynski.edziennik.data.db.migration

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

class Migration80 : Migration(79, 80) {
    override fun migrate(db: SupportSQLiteDatabase) {
        // The Homework Update
        db.execSQL("ALTER TABLE events RENAME TO _events;")
        db.execSQL("""CREATE TABLE events (
            profileId INTEGER NOT NULL,
            eventId INTEGER NOT NULL,
            eventDate TEXT NOT NULL,
            eventTime TEXT,
            eventTopic TEXT NOT NULL,
            eventColor INTEGER,
            eventType INTEGER NOT NULL,
            teacherId INTEGER NOT NULL,
            subjectId INTEGER NOT NULL,
            teamId INTEGER NOT NULL,
            eventAddedManually INTEGER NOT NULL DEFAULT 0,
            eventSharedBy TEXT DEFAULT NULL,
            eventSharedByName TEXT DEFAULT NULL,
            eventBlacklisted INTEGER NOT NULL DEFAULT 0,
            homeworkBody TEXT DEFAULT NULL,
            attachmentIds TEXT DEFAULT NULL,
            attachmentNames TEXT DEFAULT NULL,
            PRIMARY KEY(profileId, eventId)
        )""")
        db.execSQL("DROP INDEX IF EXISTS index_events_profileId_eventDate_eventStartTime")
        db.execSQL("DROP INDEX IF EXISTS index_events_profileId_eventType")
        db.execSQL("CREATE INDEX index_events_profileId_eventDate_eventTime ON events (profileId, eventDate, eventTime)")
        db.execSQL("CREATE INDEX index_events_profileId_eventType ON events (profileId, eventType)")
        db.execSQL("""
            INSERT INTO events (profileId, eventId, eventDate, eventTime, eventTopic, eventColor, eventType, teacherId, subjectId, teamId, eventAddedManually, eventSharedBy, eventSharedByName, eventBlacklisted)
            SELECT profileId, eventId, eventDate, eventStartTime, eventTopic,
            CASE eventColor WHEN -1 THEN NULL ELSE eventColor END,
            eventType, teacherId, subjectId, teamId,
            eventAddedManually, eventSharedBy, eventSharedByName, eventBlacklisted
            FROM _events
        """)
        db.execSQL("DROP TABLE _events")
    }
}
