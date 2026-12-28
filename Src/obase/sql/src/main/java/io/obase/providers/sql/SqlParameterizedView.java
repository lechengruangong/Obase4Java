/*
┌──────────────────────────────────────────────────────────────┐
│　描   述：QuerySql或者ChangeSql的参数化视图.
│　作   者：Obase开发团队
│　版权所有：武汉乐程软工科技有限公司
│　创建时间：2026-1-13 11:10:49
└──────────────────────────────────────────────────────────────┘
*/
package io.obase.providers.sql;

import io.obase.common.ObjectReferencePack;
import io.obase.providers.sql.sqlobject.ChangeSql;
import io.obase.providers.sql.sqlobject.DataParameter;
import io.obase.providers.sql.sqlobject.MonomerSource;
import io.obase.providers.sql.sqlobject.QuerySql;

import java.math.BigDecimal;
import java.sql.Time;
import java.sql.Timestamp;
import java.text.SimpleDateFormat;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

/**
 * QuerySql或者ChangeSql的参数化视图
 */
public class SqlParameterizedView {

    /**
     * 日期时间格式
     */
    private static final DateTimeFormatter DATE_TIME_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS");

    /**
     * 日期格式
     */
    private static final DateTimeFormatter DATE_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd");

    /**
     * 时间格式
     */
    private static final DateTimeFormatter TIME_FORMATTER = DateTimeFormatter.ofPattern("HH:mm:ss.SSS");

    /**
     * Sql语句
     */
    private final String sqlString;

    /**
     * 查询的Sql语句所用的参数字典
     */
    private final Map<Integer, Object> parameters;

    /**
     * 数据源类型
     */
    private final EDataSource dataSource;

    /**
     * 初始化QuerySql或者ChangeSql的参数化视图
     *
     * @param sqlString  Sql语句
     * @param parameters 查询的Sql语句所用的参数字典
     * @param dataSource 数据源类型
     */
    private SqlParameterizedView(String sqlString, Map<Integer, Object> parameters, EDataSource dataSource) {
        this.sqlString = sqlString;
        this.parameters = parameters;
        this.dataSource = dataSource;
    }

    /**
     * 获取QuerySql参数化视图
     *
     * @param querySql   查询用Sql
     * @param dataSource 查询源类型
     * @return 参数化视图
     */
    public static SqlParameterizedView getSqlParameterizedView(QuerySql querySql, EDataSource dataSource) {
        ObjectReferencePack<List<DataParameter>> parameterList = new ObjectReferencePack<>();
        parameterList.realValue = new ArrayList<>();
        String querySqlStr = querySql.toSql(dataSource, parameterList, new StandardParameterCreator());
        return getSqlParameters(parameterList, querySqlStr, dataSource);
    }

    /**
     * 获取ChangeSql参数化视图
     *
     * @param changeSql  修改用Sql
     * @param dataSource 查询源类型
     * @return 参数化视图
     */
    public static SqlParameterizedView getSqlParameterizedView(ChangeSql changeSql, EDataSource dataSource) {
        ObjectReferencePack<List<DataParameter>> parameterList = new ObjectReferencePack<>();
        parameterList.realValue = new ArrayList<>();
        String changeSqlStr = changeSql.toSql(dataSource, parameterList, new StandardParameterCreator());
        if (changeSql.getSource() instanceof MonomerSource) {
            MonomerSource monomerSource = (MonomerSource) changeSql.getSource();
            //如果是空字符串 是因为调用了清除Symbol 此时应还原
            if (monomerSource.getSymbol() != null && monomerSource.getSymbol().isEmpty())
                monomerSource.resetSymbol();
        }
        return getSqlParameters(parameterList, changeSqlStr, dataSource);
    }

    /**
     * 获取参数的具体值
     *
     * @param parameterList 参数列表
     * @param querySqlStr   参数字符串
     * @param dataSource    数据源类型
     * @return 参数化视图
     */
    private static SqlParameterizedView getSqlParameters(ObjectReferencePack<List<DataParameter>> parameterList, String querySqlStr, EDataSource dataSource) {
        parameterList.realValue = parameterList.realValue.stream().sorted(Comparator.comparing(p -> p.Index)).collect(Collectors.toList());
        Map<Integer, Object> parameters = new HashMap<>();
        for (DataParameter dataParameter : parameterList.realValue) {
            parameters.put(dataParameter.Index, dataParameter.Value);
        }
        return new SqlParameterizedView(querySqlStr, parameters, dataSource);
    }

    /**
     * 获取Sql语句
     *
     * @return Sql语句
     */
    public String getSqlString() {
        return this.sqlString;
    }

    /**
     * 获取Sql语句所用的参数字典
     *
     * @return 查询的Sql语句所用的参数字典
     */
    public Map<Integer, Object> getParameters() {
        return this.parameters;
    }

    /**
     * 获取数据源类型
     *
     * @return 数据源类型
     */
    public EDataSource getDataSource() {
        return this.dataSource;
    }

    /**
     * 获取Sql的简单表示形式：已按数据源将参数替换为对应的SQL字面量，可直接执行。
     * 注意：该字符串不进行参数化，不应用于拼接不可信的外部输入；需要参数化执行时请使用getSqlString()与getParameters()。
     *
     * @return 查询Sql的简单表示形式
     */
    public String getSimpleSqlString() {
        if (this.sqlString == null || this.parameters == null || this.parameters.isEmpty()) return this.sqlString;
        List<Integer> keys = new ArrayList<>(this.parameters.keySet());
        Collections.sort(keys);
        StringBuilder builder = new StringBuilder(this.sqlString.length());
        int parameterIndex = 0;
        boolean inStringLiteral = false;
        for (int index = 0; index < this.sqlString.length(); index++) {
            char current = this.sqlString.charAt(index);
            if (current == '\'') {
                builder.append(current);
                if (inStringLiteral && index + 1 < this.sqlString.length() && this.sqlString.charAt(index + 1) == '\'') {
                    builder.append('\'');
                    index++;
                } else {
                    inStringLiteral = !inStringLiteral;
                }
                continue;
            }
            if (!inStringLiteral && current == '?' && parameterIndex < keys.size()) {
                Integer key = keys.get(parameterIndex++);
                builder.append(this.formatLiteral(this.parameters.get(key)));
                continue;
            }
            builder.append(current);
        }
        return builder.toString();
    }

    /**
     * 将参数值格式化为当前数据源的SQL字面量。
     *
     * @param value 参数值
     * @return 可直接嵌入Sql的字面量
     */
    private String formatLiteral(Object value) {
        if (value == null) return "NULL";
        if (value instanceof Boolean) {
            boolean boolValue = (Boolean) value;
            if (this.dataSource == EDataSource.PostgreSql) return boolValue ? "TRUE" : "FALSE";
            return boolValue ? "1" : "0";
        }
        if (value instanceof BigDecimal) return ((BigDecimal) value).toPlainString();
        if (value instanceof Number) return value.toString();
        if (value instanceof Character || value instanceof String) return this.formatStringLiteral(value.toString());
        if (value instanceof UUID) return this.quoteLiteral(value.toString().toUpperCase(Locale.ROOT));
        if (value instanceof Timestamp || value instanceof java.sql.Date || value instanceof Time) {
            return this.quoteLiteral(value.toString());
        }
        if (value instanceof LocalDateTime) return this.quoteLiteral(((LocalDateTime) value).format(DATE_TIME_FORMATTER));
        if (value instanceof LocalDate) return this.quoteLiteral(((LocalDate) value).format(DATE_FORMATTER));
        if (value instanceof LocalTime) return this.quoteLiteral(((LocalTime) value).format(TIME_FORMATTER));
        if (value instanceof Date) {
            return this.quoteLiteral(new SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS").format((Date) value));
        }
        if (value instanceof Enum<?>) return String.valueOf(((Enum<?>) value).ordinal());
        return this.formatStringLiteral(value.toString());
    }

    /**
     * 将字符串格式化为当前数据源的字符串字面量。
     * SqlServer使用N前缀保留Unicode字符；MySql额外转义反斜杠与控制字符；单引号统一双写。
     *
     * @param value 字符串值
     * @return 字符串字面量
     */
    private String formatStringLiteral(String value) {
        StringBuilder builder = new StringBuilder(value.length() + 4);
        if (this.dataSource == EDataSource.SqlServer) builder.append('N');
        builder.append('\'');
        for (int index = 0; index < value.length(); index++) {
            char current = value.charAt(index);
            if (current == '\'') {
                builder.append("''");
            } else if (this.dataSource == EDataSource.MySql) {
                switch (current) {
                    case '\\':
                        builder.append("\\\\");
                        break;
                    case '\0':
                        builder.append("\\0");
                        break;
                    case '\n':
                        builder.append("\\n");
                        break;
                    case '\r':
                        builder.append("\\r");
                        break;
                    case '\u001a':
                        builder.append("\\Z");
                        break;
                    default:
                        builder.append(current);
                        break;
                }
            } else {
                builder.append(current);
            }
        }
        builder.append('\'');
        return builder.toString();
    }

    /**
     * 用单引号引用已格式化的字面量文本，并双写其中的单引号。
     *
     * @param text 字面量文本
     * @return 加引号后的字面量
     */
    private String quoteLiteral(String text) {
        return "'" + text.replace("'", "''") + "'";
    }

}
