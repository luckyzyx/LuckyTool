package com.luckyzyx.luckytool.utils

import android.database.Cursor
import android.database.sqlite.SQLiteDatabase

/**
 * SQLite 数据库便捷入口：统一打开数据库并封装空数据库上的整表查询。
 * 打开操作会抛 SQLiteException，由调用方按业务决定是否捕获。
 */
@Suppress("unused")
object SQLiteUtils {

    /** 只读模式标志，直接透传 SQLiteDatabase.OPEN_READONLY */
    const val readOnly = SQLiteDatabase.OPEN_READONLY
    /** 读写模式标志，直接透传 SQLiteDatabase.OPEN_READWRITE */
    const val readWrite = SQLiteDatabase.OPEN_READWRITE

    /**
     * 按指定访问模式打开已存在的数据库文件；文件不存在或损坏时抛 SQLiteException。
     * @param dbPath String 数据库路径
     * @param mode Int 数据库访问模式
     * @return SQLiteDatabase?
     */
    fun openDataBase(dbPath: String, mode: Int): SQLiteDatabase? {
        return SQLiteDatabase.openDatabase(dbPath, null, mode)
    }


    /**
     * 打开数据库，文件不存在时创建；路径不可写时抛 SQLiteException。
     * @param dbPath String 数据库路径
     * @return SQLiteDatabase?
     */
    fun openOrCreateDataBase(dbPath: String): SQLiteDatabase? {
        return SQLiteDatabase.openOrCreateDatabase(dbPath, null)
    }

    /**
     * 查询整张表的数据；数据库为 null 时返回 null。返回的 Cursor 由调用方负责关闭。
     * @receiver SQLiteDatabase?
     * @param table String
     * @return Cursor?
     */
    fun SQLiteDatabase?.getTableData(table: String): Cursor? {
        return this?.query(table, null, null, null, null, null, null)
    }

}