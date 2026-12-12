package io.obase.providers.sql.sqlobject;

import io.obase.common.ObjectReferencePack;
import io.obase.providers.sql.EDataSource;

import java.util.ArrayList;
import java.util.List;

/**
 * 逐行插入Sql对象:N段"单行INSERT + 取标识语句"串成一条命令 一次往返执行
 * 用于自增标识需要逐行精确取回的场景
 */
public class PerRowBatchInsertSql extends SqlBase {

    /**
     * 目标表名
     */
    private final String targetTable;

    /**
     * 字段名集合
     */
    private final List<String> columns;

    /**
     * 每行一列一个设值器
     */
    private final List<IFieldSetter[]> rows;

    /**
     * 每行插入后紧跟的取标识语句
     */
    private final String identityStatement;

    /**
     * 创建逐行插入Sql对象
     *
     * @param targetTable       目标表名
     * @param columns           字段名集合(不含引用符)
     * @param rows              每行一列一个设值器
     * @param identityStatement 每行插入后紧跟的取标识语句
     */
    public PerRowBatchInsertSql(String targetTable, List<String> columns, List<IFieldSetter[]> rows,
                                String identityStatement) {
        if (targetTable == null || targetTable.isEmpty())
            throw new IllegalArgumentException("目标表名不能为空");
        if (columns == null || columns.isEmpty()) throw new IllegalArgumentException("字段集合不能为空");
        if (rows == null || rows.isEmpty()) throw new IllegalArgumentException("行集合不能为空");
        if (identityStatement == null || identityStatement.isEmpty())
            throw new IllegalArgumentException("取标识语句不能为空");

        this.targetTable = targetTable;
        this.columns = new ArrayList<>(columns);
        this.rows = new ArrayList<>(rows);
        this.identityStatement = identityStatement;
        this.setSqlType(ESqlType.Insert);
    }

    /**
     * 针对指定的数据源类型 根据查询Sql语句的对象表示法生成Sql语句
     *
     * @param sourceType 数据源类型
     * @return Sql语句
     */
    @Override
    public String toSql(EDataSource sourceType) {
        StringBuilder builder = new StringBuilder(256);
        for (int i = 0; i < this.rows.size(); i++) {
            if (i > 0) builder.append(' ');
            builder.append(buildHead(sourceType));
            builder.append(columnsSql(sourceType));
            IFieldSetter[] setters = this.rows.get(i);
            builder.append(" VALUES(");
            for (int j = 0; j < setters.length; j++) {
                if (j > 0) builder.append(',');
                ObjectReferencePack<String> field = new ObjectReferencePack<>();
                builder.append(setters[j].toString(field, sourceType));
            }
            builder.append(')');
            builder.append(this.identityStatement);
        }
        return builder.toString();
    }

    /**
     * 使用参数化的方式 和 指定的数据源 将Sql对象表示为Sql字符串
     *
     * @param sourceType    数据源类型
     * @param sqlParameters 参数列表
     * @param creator       参数构造器
     * @return Sql语句
     */
    @Override
    public String toSql(EDataSource sourceType, ObjectReferencePack<List<DataParameter>> sqlParameters,
                        IParameterCreator creator) {
        sqlParameters.realValue = new ArrayList<>(this.rows.size() * this.columns.size());
        StringBuilder builder = new StringBuilder(256);
        for (int i = 0; i < this.rows.size(); i++) {
            if (i > 0) builder.append(' ');
            builder.append(buildHead(sourceType));
            builder.append(columnsSql(sourceType));
            IFieldSetter[] setters = this.rows.get(i);
            builder.append(" VALUES(");
            for (int j = 0; j < setters.length; j++) {
                if (j > 0) builder.append(',');
                ObjectReferencePack<DataParameter> parameter = new ObjectReferencePack<>();
                ObjectReferencePack<String> field = new ObjectReferencePack<>();
                builder.append(setters[j].toString(parameter, field, sourceType, creator));
                sqlParameters.realValue.add(parameter.realValue);
            }
            builder.append(')');
            builder.append(this.identityStatement);
        }
        DataParameterSorter.sort(sqlParameters.realValue);
        return builder.toString();
    }

    /**
     * 使用参数化的方式 和 默认的数据源 将Sql对象表示为Sql字符串
     *
     * @param sqlParameters 参数列表
     * @param creator       参数构造器
     * @return Sql语句
     */
    @Override
    public String toSql(ObjectReferencePack<List<DataParameter>> sqlParameters, IParameterCreator creator) {
        return this.toSql(EDataSource.SqlServer, sqlParameters, creator);
    }

    /**
     * 生成INSERT INTO子句
     *
     * @param sourceType 数据源类型
     * @return INSERT INTO子句
     */
    private String buildHead(EDataSource sourceType) {
        return "INSERT INTO " + quoteTable(this.targetTable, sourceType);
    }

    /**
     * 生成列清单
     *
     * @param sourceType 数据源类型
     * @return 列清单
     */
    private String columnsSql(EDataSource sourceType) {
        List<String> fields = new ArrayList<>(this.columns.size());
        for (String column : this.columns) fields.add(new Field(column).toString(sourceType));
        return "(" + String.join(",", fields) + ")";
    }

    /**
     * 引用表名
     *
     * @param table      表名
     * @param sourceType 数据源类型
     * @return 带引用符的表名
     */
    private String quoteTable(String table, EDataSource sourceType) {
        switch (sourceType) {
            case SqlServer:
                return "[" + table + "]";
            case PostgreSql:
            case Oracle:
                return "\"" + table + "\"";
            default:
                return "`" + table + "`";
        }
    }
}
