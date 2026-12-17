package io.obase.providers.sql.common;

import io.obase.providers.sql.EDataSource;

/**
 * 批量插入的分块规则:按数据源的参数上限与单语句默认行数上限计算每语句行数
 */
public class BatchInsertChunkSizeResolver {

    /**
     * 获取数据源单条语句的参数个数上限(已留安全余量)
     *
     * @param sourceType 数据源类型
     * @return 参数个数上限
     */
    public static int parameterLimit(EDataSource sourceType) {
        switch (sourceType) {
            case SqlServer:
                //硬上限2100
                return 2000;
            case Sqlite:
                //旧版SQLITE_MAX_VARIABLE_NUMBER为999
                return 900;
            case MySql:
            case PostgreSql:
                //上限65535
                return 60000;
            default:
                return 900;
        }
    }

    /**
     * 获取数据源单条语句的默认行数上限
     *
     * @param sourceType 数据源类型
     * @return 默认行数上限
     */
    public static int defaultRowsPerStatement(EDataSource sourceType) {
        switch (sourceType) {
            case MySql:
            case PostgreSql:
            case SqlServer:
                return 1000;
            case Sqlite:
                return 500;
            default:
                return 500;
        }
    }

    /**
     * 计算每语句行数
     *
     * @param sourceType  数据源类型
     * @param columnCount 每行参数(列)个数
     * @param userLimit   用户指定的每语句行数上限 小于等于0表示按默认值
     * @return 每语句行数(不小于1)
     */
    public static int resolve(EDataSource sourceType, int columnCount, int userLimit) {
        int byParameter = Math.max(1, parameterLimit(sourceType) / Math.max(1, columnCount));
        int rows = Math.min(byParameter, defaultRowsPerStatement(sourceType));
        if (userLimit > 0) rows = Math.min(rows, userLimit);
        return Math.max(1, rows);
    }
}
