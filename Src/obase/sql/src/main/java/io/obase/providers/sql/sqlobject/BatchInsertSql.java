package io.obase.providers.sql.sqlobject;

import io.obase.common.ObjectReferencePack;
import io.obase.providers.sql.EDataSource;

import java.util.ArrayList;
import java.util.List;

/**
 * 多行插入Sql对象:一次插入多行(INSERT ... VALUES (...),(...))
 * 可选生成SqlServer的OUTPUT INSERTED子句或PostgreSql/Sqlite的RETURNING子句以取回标识
 */
public class BatchInsertSql extends SqlBase {

    /**
     * 目标表名
     */
    private final String targetTable;

    /**
     * 字段名集合(不含引用符)
     */
    private final List<String> columns;

    /**
     * 每行一列一个设值器
     */
    private final List<IFieldSetter[]> rows;

    /**
     * 取回标识的列名 null表示不取回
     */
    private final String returningColumn;

    /**
     * 创建多行插入Sql对象
     *
     * @param targetTable     目标表名
     * @param columns         字段名集合(不含引用符)
     * @param rows            每行一列一个设值器
     * @param returningColumn 取回标识的列名 为null时不取回
     */
    public BatchInsertSql(String targetTable, List<String> columns, List<IFieldSetter[]> rows,
                          String returningColumn) {
        if (targetTable == null || targetTable.isEmpty())
            throw new IllegalArgumentException("目标表名不能为空");
        if (columns == null || columns.isEmpty()) throw new IllegalArgumentException("字段集合不能为空");
        if (rows == null || rows.isEmpty()) throw new IllegalArgumentException("行集合不能为空");

        this.targetTable = targetTable;
        this.columns = new ArrayList<>(columns);
        this.rows = new ArrayList<>(rows);
        this.returningColumn = returningColumn;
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
        StringBuilder values = new StringBuilder(256);
        for (int i = 0; i < this.rows.size(); i++) {
            values.append(i == 0 ? "(" : ",(");
            IFieldSetter[] setters = this.rows.get(i);
            for (int j = 0; j < setters.length; j++) {
                if (j > 0) values.append(',');
                values.append(literalValue(setters[j], sourceType));
            }
            values.append(')');
        }

        StringBuilder sql = new StringBuilder(buildHead(sourceType));
        sql.append(columnsSql(sourceType));
        if (isSqlServerOutput(sourceType))
            sql.append(" OUTPUT INSERTED.").append(quoteField(this.returningColumn, sourceType));
        sql.append(" VALUES").append(values);
        if (isReturning(sourceType))
            sql.append(" RETURNING ").append(quoteField(this.returningColumn, sourceType));
        return sql.toString();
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

        //先渲染各行 同时从第一行取得列名(与单条路径的引用方式一致)
        List<String> columnNames = new ArrayList<>(this.columns.size());
        StringBuilder values = new StringBuilder(256);
        for (int i = 0; i < this.rows.size(); i++) {
            values.append(i == 0 ? "(" : ",(");
            IFieldSetter[] setters = this.rows.get(i);
            for (int j = 0; j < setters.length; j++) {
                if (j > 0) values.append(',');
                ObjectReferencePack<DataParameter> parameter = new ObjectReferencePack<>();
                ObjectReferencePack<String> field = new ObjectReferencePack<>();
                values.append(setters[j].toString(parameter, field, sourceType, creator));
                sqlParameters.realValue.add(parameter.realValue);
                if (i == 0) columnNames.add(field.realValue.trim());
            }
            values.append(')');
        }

        StringBuilder sql = new StringBuilder(buildHead(sourceType));
        sql.append("(").append(String.join(",", columnNames)).append(")");
        if (isSqlServerOutput(sourceType))
            sql.append(" OUTPUT INSERTED.").append(quoteField(this.returningColumn, sourceType));
        sql.append(" VALUES").append(values);
        DataParameterSorter.sort(sqlParameters.realValue);
        if (isReturning(sourceType))
            sql.append(" RETURNING ").append(quoteField(this.returningColumn, sourceType));
        return sql.toString();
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
     * 生成INSERT INTO子句及可选OUTPUT子句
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
        for (String column : this.columns) fields.add(this.quoteField(column, sourceType));
        return "(" + String.join(",", fields) + ")";
    }

    /**
     * 指示是否生成SqlServer的OUTPUT子句
     *
     * @param sourceType 数据源类型
     * @return 需要生成时为true
     */
    private boolean isSqlServerOutput(EDataSource sourceType) {
        return this.returningColumn != null && !this.returningColumn.isEmpty() &&
                sourceType == EDataSource.SqlServer;
    }

    /**
     * 指示是否生成RETURNING子句
     *
     * @param sourceType 数据源类型
     * @return 需要生成时为true
     */
    private boolean isReturning(EDataSource sourceType) {
        return this.returningColumn != null && !this.returningColumn.isEmpty() &&
                (sourceType == EDataSource.PostgreSql || sourceType == EDataSource.Sqlite);
    }

    /**
     * 引用字段名
     *
     * @param field      字段名
     * @param sourceType 数据源类型
     * @return 带引用符的字段名
     */
    private String quoteField(String field, EDataSource sourceType) {
        return new Field(field).toString(sourceType);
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

    /**
     * 生成值的字面量形式(仅供日志与审计)
     *
     * @param setter     设值器
     * @param sourceType 数据源类型
     * @return 值的字面量形式
     */
    private String literalValue(IFieldSetter setter, EDataSource sourceType) {
        ObjectReferencePack<String> field = new ObjectReferencePack<>();
        return setter.toString(field, sourceType);
    }
}
