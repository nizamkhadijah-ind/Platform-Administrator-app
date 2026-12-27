package com.sumberbarokah.adminapp.core.database.migration

import androidx.room.migration.Migration

/**
 * Registry migrasi eksplisit untuk AppDatabase.
 *
 * Saat T01 (version = 1), belum ada versi database rilis sebelumnya sehingga
 * tidak ada migration palsu yang didaftarkan. Ketika skema dinaikkan pada
 * versi berikutnya, tambahkan objek Migration eksplisit (mis. MIGRATION_1_2)
 * ke [ALL_MIGRATIONS]. Destructive migration dilarang sesuai
 * docs/03-DATABASE-SCHEMA.md dan docs/06-AI-CODING-RULES.md.
 */
object AppDatabaseMigrations {
    val ALL_MIGRATIONS: Array<Migration> = emptyArray()
}
