package io.obase.providers.sql.common;

import io.obase.core.common.Utils;
import io.obase.providers.sql.EDataSource;

import java.util.ArrayList;
import java.util.List;

/**
 * 批量插入的自增标识取回策略:按数据源选择精确取回 首行反推或逐行取回
 */
public class IdentityRetriever {

    /**
     * 指示数据源是否支持在插入语句中精确取回标识(OUTPUT/RETURNING)
     *
     * @param sourceType 数据源类型
     * @return 支持时为true
     */
    public static boolean supportsExact(EDataSource sourceType) {
        return sourceType == EDataSource.SqlServer || sourceType == EDataSource.PostgreSql ||
                sourceType == EDataSource.Sqlite;
    }

    /**
     * 指示数据源是否支持按末行标识反推区间
     *
     * @param sourceType 数据源类型
     * @return 支持时为true
     */
    public static boolean supportsArithmetic(EDataSource sourceType) {
        switch (sourceType) {
            case MySql:
            case SqlServer:
            case PostgreSql:
            case Sqlite:
                return true;
            default:
                return false;
        }
    }

    /**
     * 指示数据源是否支持把逐行插入与逐行取标识串成一条命令
     * SqlServer的OUTPUT是INSERT的子句 无法串成独立语句
     *
     * @param sourceType 数据源类型
     * @return 支持时为true
     */
    public static boolean supportsPerRowInCommand(EDataSource sourceType) {
        return sourceType == EDataSource.MySql || sourceType == EDataSource.PostgreSql ||
                sourceType == EDataSource.Sqlite;
    }

    /**
     * 获取取末行标识的标量查询语句
     * 注意:SqlServer使用SCOPE_IDENTITY()而不是@@IDENTITY 避免触发器污染
     *
     * @param sourceType 数据源类型
     * @return 取末行标识的查询语句
     */
    public static String lastIdentitySql(EDataSource sourceType) {
        switch (sourceType) {
            case SqlServer:
                return "SELECT SCOPE_IDENTITY()";
            case PostgreSql:
                return "SELECT lastval()";
            case Sqlite:
                return "SELECT last_insert_rowid()";
            case MySql:
                return "SELECT LAST_INSERT_ID()";
            default:
                throw new IllegalArgumentException("不支持的数据源" + sourceType);
        }
    }

    /**
     * 获取PerRow形态下每一行插入后紧跟的取标识语句
     *
     * @param sourceType 数据源类型
     * @return 取标识语句 不支持时返回null
     */
    public static String perRowIdentitySql(EDataSource sourceType) {
        switch (sourceType) {
            case MySql:
                return ";SELECT LAST_INSERT_ID();";
            case PostgreSql:
                return ";SELECT lastval();";
            case Sqlite:
                return ";SELECT last_insert_rowid();";
            default:
                return null;
        }
    }

    /**
     * 把数据库返回的标识转换为键属性的类型
     *
     * @param value   数据库返回的标识
     * @param keyType 键属性的类型
     * @return 转换后的标识
     */
    public static Object convert(Object value, Class<?> keyType) {
        if (value == null) return null;
        return keyType == null ? value : Utils.convertDbValue(value, keyType);
    }

    /**
     * 按末行标识与插入行数反推整批标识
     * MySql的LAST_INSERT_ID()返回首行 其余数据源返回末行
     *
     * @param sourceType   数据源类型
     * @param lastIdentity 取回的标识
     * @param count        本次实际插入的行数
     * @param keyType      键属性的类型
     * @return 按插入顺序排列的标识集合
     */
    public static List<Object> buildByArithmetic(EDataSource sourceType, Object lastIdentity, int count,
                                                 Class<?> keyType) {
        List<Object> identities = new ArrayList<>(count);
        if (count <= 0 || lastIdentity == null) return identities;

        long last = Long.parseLong(lastIdentity.toString());
        if (sourceType == EDataSource.MySql)
            //返回首行 [last, last + N - 1]
            for (int i = 0; i < count; i++)
                identities.add(convert(last + i, keyType));
        else
            //返回末行 [last - N + 1, last]
            for (int i = 0; i < count; i++)
                identities.add(convert(last - (count - 1) + i, keyType));

        return identities;
    }
}
