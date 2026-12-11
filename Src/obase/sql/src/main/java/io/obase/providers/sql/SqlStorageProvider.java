/*
┌──────────────────────────────────────────────────────────────┐
│　描   述：特定于SQL源的存储提供程序.
│　作   者：Obase开发团队
│　版权所有：武汉乐程软工科技有限公司
│　创建时间：2026-1-12 11:48:48
└──────────────────────────────────────────────────────────────┘
*/
package io.obase.providers.sql;

import io.obase.common.ActionWithOneArg;
import io.obase.common.ObjectReferencePack;
import io.obase.core.IBatchInsertStorageProvider;
import io.obase.core.IMappingWorkflow;
import io.obase.core.IStorageProvider;
import io.obase.core.SubTreeEvaluator;
import io.obase.core.common.EIsolationLevel;
import io.obase.core.expression.LambdaExpression;
import io.obase.core.expression.ParameterExpression;
import io.obase.core.mapping.pipeline.PostExecuteCommandEventArgs;
import io.obase.core.mapping.pipeline.PreExecuteCommandEventArgs;
import io.obase.core.mapping.pipeline.QueryEventArgs;
import io.obase.core.odm.*;
import io.obase.core.odm.objectSys.AssociationTree;
import io.obase.core.odm.objectSys.IAttachObject;
import io.obase.core.query.OpExecutor;
import io.obase.core.query.QueryContext;
import io.obase.core.query.QueryOp;
import io.obase.core.query.oop.OopPipelineBuilder;
import io.obase.core.saving.BatchInsertMetadata;
import io.obase.core.saving.BatchInsertOptions;
import io.obase.core.saving.BatchInsertResult;
import io.obase.core.saving.EIdentityRetrieval;
import io.obase.core.saving.IAmbientTransactionable;
import io.obase.core.saving.ITransactionable;
import io.obase.core.saving.NothingUpdatedException;
import io.obase.providers.sql.common.BatchInsertChunkSizeResolver;
import io.obase.providers.sql.common.IdentityRetriever;
import io.obase.providers.sql.common.SqlUtils;
import io.obase.providers.sql.rop.*;
import io.obase.providers.sql.sqlobject.*;
import org.apache.commons.lang3.time.StopWatch;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

/**
 * 特定于SQL源的存储提供程序。
 * 实施说明
 * 对ExecutePipeline方法的实现：
 * (1)穿越运算管道取出最后一个节点（RopTerminator），设置包含树；
 * (2)执行运算管道，然后从关系运算上下文取出QuerySql，执行Sql语句；
 * (3)使用结果读取器（Query.Rop.ResultReader）工厂生产相应读取器，从Sql执行结果中读取对象实例，参见顺序图“Rop/查询执行器/执行查询”。
 */
public class SqlStorageProvider implements ITransactionable, IStorageProvider, IAmbientTransactionable,
        IBatchInsertStorageProvider {

    /**
     * SQL语句执行器
     */
    private final ISqlExecutor sqlExecutor;

    /**
     * 本地事务是否开始
     */
    private boolean transactionBegun;

    /**
     * 创建SqlStorageProvider实例
     *
     * @param sqlExecutor Sql执行器
     */
    public SqlStorageProvider(ISqlExecutor sqlExecutor) {
        this.sqlExecutor = sqlExecutor;
    }

    /**
     * 准备存储资源,如打开数据库连接
     */
    @Override
    public void prepareResource() {
        this.sqlExecutor.openConnection();
    }

    /**
     * 释放存储资源,如关闭数据库连接
     */
    @Override
    public void releaseResource() {
        this.sqlExecutor.closeConnection();
    }

    /**
     * 获取一个值，该值指示是否已开启本地事务
     *
     * @return 指示是否已开启本地事务
     */
    @Override
    public boolean getTransactionBegun() {
        this.transactionBegun = this.sqlExecutor.getTransactionBegun();
        return this.transactionBegun;
    }

    /**
     * 启动一个新的映射工作流
     *
     * @return 一个用于跟踪工作流的对象，它实现了IMappingWorkflow接口
     */
    @Override
    public IMappingWorkflow createMappingWorkflow() {
        return new SqlMappingWorkflow(this.sqlExecutor);
    }

    /**
     * 删除符合指定条件的对象
     *
     * @param objType               要删除的对象的类型
     * @param filterExpression      用于测试对象是否符合条件的断言函数
     * @param preExecutionCallback  一个委托，代表在执行存储指令（如SQL语句）前回调的方法
     * @param postExecutionCallback 一个委托，代表在执行存储指令（如SQL语句）后回调的方法
     * @return 受影响的行数
     */
    @Override
    public int delete(ObjectType objType, LambdaExpression filterExpression, ActionWithOneArg<PreExecuteCommandEventArgs> preExecutionCallback, ActionWithOneArg<PostExecuteCommandEventArgs> postExecutionCallback) {
        ObjectReferencePack<ISource> source = new ObjectReferencePack<>();
        ObjectReferencePack<ICriteria> criteria = new ObjectReferencePack<>();
        //构造Sql
        this.getSourceAndCriteria(filterExpression, objType.getModel(), source, criteria, objType.getClrType());
        ChangeSql sql = new ChangeSql(source.realValue, criteria.realValue);
        sql.setTargetSource(new SimpleSource(objType.getTargetTable()));
        if (source.realValue instanceof MonomerSource) {
            MonomerSource monomerSource = (MonomerSource) source.realValue;
            sql.setTargetSource(monomerSource);
        }

        return this.executeSql(preExecutionCallback, postExecutionCallback, sql);
    }

    /**
     * 搜索符合指定条件的对象，为其属性（部分或全部）设置新值。
     *
     * @param objType               要修改其属性的对象的类型
     * @param filterExpression      用于测试对象是否符合条件的断言函数
     * @param newValues             存储属性新值的字典
     * @param preExecutionCallback  一个委托，代表在执行存储指令（如SQL语句）前回调的方法
     * @param postExecutionCallback 一个委托，代表在执行存储指令（如SQL语句）后回调的方法
     * @return 受影响的行数
     */
    @Override
    public int setAttributes(ObjectType objType, LambdaExpression filterExpression, Map<String, Object> newValues, ActionWithOneArg<PreExecuteCommandEventArgs> preExecutionCallback, ActionWithOneArg<PostExecuteCommandEventArgs> postExecutionCallback) {
        //检查传入的集合
        for (String valuePair : newValues.keySet()) {
            //无法找到对应的属性 键可以是属性名称 也可以是映射字段名
            if (findAttribute(objType, valuePair) == null)
                throw new IllegalArgumentException("映射集合中的" + valuePair + "无法与对象中任意属性相对应");
            //要改动的属性名称为自增主键
            checkKeyIsSelfIncreased(objType, valuePair);
        }

        List<IFieldSetter> setters = new ArrayList<>();
        for (String key : newValues.keySet()) {
            Attribute attribute = findAttribute(objType, key);
            if (attribute == null)
                throw new IllegalArgumentException("映射集合中的" + key + "无法找到对应的属性");
            IFieldSetter set = SqlUtils.getFieldSetter(attribute.getDataType(), attribute.getTargetField(), newValues.get(key), false, null);
            setters.add(set);
        }

        ChangeSql sql = this.getChangeSql(objType, filterExpression, setters);

        return this.executeSql(preExecutionCallback, postExecutionCallback, sql);
    }

    /**
     * 搜索符合指定条件的对象，为其属性（部分或全部）施加一个增量
     *
     * @param objType               要修改其属性的对象的类型
     * @param filterExpression      用于测试对象是否符合条件的断言函数
     * @param increaseValues        存储增量值的字典
     * @param preExecutionCallback  一个委托，代表在执行存储指令（如SQL语句）前回调的方法
     * @param postExecutionCallback 一个委托，代表在执行存储指令（如SQL语句）后回调的方法
     * @return 受影响的行数
     */
    @Override
    public int increaseAttributes(ObjectType objType, LambdaExpression filterExpression, Map<String, Object> increaseValues, ActionWithOneArg<PreExecuteCommandEventArgs> preExecutionCallback, ActionWithOneArg<PostExecuteCommandEventArgs> postExecutionCallback) {
        //检查传入的集合
        for (String valuePair : increaseValues.keySet()) {
            //无法找到对应的属性 键可以是属性名称 也可以是映射字段名
            if (findAttribute(objType, valuePair) == null)
                throw new IllegalArgumentException("映射集合中的" + valuePair + "无法与对象中任意属性相对应");
            //要改动的属性名称为自增主键
            checkKeyIsSelfIncreased(objType, valuePair);
        }

        List<IFieldSetter> setters = new ArrayList<>();
        for (String key : increaseValues.keySet()) {
            Attribute attribute = findAttribute(objType, key);
            if (attribute == null)
                throw new IllegalArgumentException("映射集合中的" + key + "无法找到对应的属性");
            //增量只支持基础类型与包装类型
            if (!isValueType(attribute.getDataType()))
                throw new IllegalArgumentException("无法为非值类型" + key + "创建增量字段设值器");
            IFieldSetter set = SqlUtils.getFieldSetter(attribute.getDataType(), attribute.getTargetField(), increaseValues.get(key), true, null);
            setters.add(set);
        }

        ChangeSql sql = this.getChangeSql(objType, filterExpression, setters);

        return this.executeSql(preExecutionCallback, postExecutionCallback, sql);
    }

    /**
     * 按属性名称或映射字段名查找属性
     *
     * @param objType 要在其中查找属性的对象类型
     * @param key     属性名称或映射字段名
     * @return 找到的属性 找不到返回null
     */
    private static Attribute findAttribute(ObjectType objType, String key) {
        //属性名称优先 其次是映射字段名
        Attribute attribute = objType.getAttribute(key);
        if (attribute == null) attribute = objType.findAttributeByTargetField(key);
        if (attribute == null) throw new IllegalArgumentException("映射集合中的" + key + "无法与对象中任意属性相对应");
        return attribute;
    }

    /**
     * 检查要改动的属性是否为自增主键
     *
     * @param objType 要检查的对象类型
     * @param key     属性名称或映射字段名
     */
    private static void checkKeyIsSelfIncreased(ObjectType objType, String key) {
        if (!(objType instanceof EntityType)) return;
        EntityType entityType = (EntityType) objType;
        if (entityType.getKeyIsSelfIncreased() && (entityType.getKeyAttributes().contains(key) || entityType.getKeyFields().contains(key)))
            throw new IllegalArgumentException("不能更改自增主键" + key + "的值");
    }

    /**
     * 判断数据类型是否为值类型 即基础类型或包装类型
     *
     * @param dataType 数据类型
     * @return 是否为值类型
     */
    private static boolean isValueType(Class<?> dataType) {
        if (dataType == null) return false;
        return dataType.isPrimitive() || Number.class.isAssignableFrom(dataType)
                || dataType == Boolean.class || dataType == Character.class;
    }

    /**
     * 生成修改Sql语句
     *
     * @param objType          对象类型
     * @param filterExpression 筛选表达式
     * @param setters          设值器集合
     * @return Sql语句
     */
    private ChangeSql getChangeSql(ObjectType objType, LambdaExpression filterExpression, List<IFieldSetter> setters) {
        ObjectReferencePack<ISource> source = new ObjectReferencePack<>();
        ObjectReferencePack<ICriteria> criteria = new ObjectReferencePack<>();
        //构造Sql
        this.getSourceAndCriteria(filterExpression, objType.getModel(), source, criteria, objType.getClrType());
        ChangeSql sql = new ChangeSql(source.realValue, criteria.realValue, setters);
        sql.setTargetSource(new SimpleSource(objType.getTargetTable()));
        if (source.realValue instanceof MonomerSource) {
            MonomerSource monomerSource = (MonomerSource) source.realValue;
            sql.setTargetSource(monomerSource);
        }
        return sql;
    }

    /**
     * 执行就地修改Sql
     *
     * @param preExecutionCallback  执行存储指令（如SQL语句）前回调的方法
     * @param postExecutionCallback 执行存储指令（如SQL语句）后回调的方法
     * @param sql                   执行的Sql
     * @return 受影响的行数
     */
    private int executeSql(ActionWithOneArg<PreExecuteCommandEventArgs> preExecutionCallback, ActionWithOneArg<PostExecuteCommandEventArgs> postExecutionCallback, ChangeSql sql) {
        StopWatch watch = new StopWatch();
        int affectCount;

        //触发事件
        if (preExecutionCallback != null) {
            preExecutionCallback.invoke(new PreExecuteCommandEventArgs(sql, this));
        }

        //执行Sql
        try {
            ObjectReferencePack<List<DataParameter>> sqlParameters = new ObjectReferencePack<>();
            sqlParameters.realValue = new ArrayList<>();
            String sqlStr = sql.toSql(this.sqlExecutor.getSourceType(), sqlParameters, this.sqlExecutor.createParameterCreator());
            watch.start();
            affectCount = this.sqlExecutor.execute(sqlStr, sqlParameters.realValue.toArray(new DataParameter[0]));
            watch.stop();
            if (postExecutionCallback != null) {
                postExecutionCallback.invoke(new PostExecuteCommandEventArgs(sql, this, affectCount, null));
            }
        } catch (NothingUpdatedException e) {
            watch.stop();
            affectCount = 0;
            if (postExecutionCallback != null) {
                postExecutionCallback.invoke(new PostExecuteCommandEventArgs(sql, this, affectCount, null));
            }
        } catch (Exception ex) {
            watch.stop();
            affectCount = 0;
            if (postExecutionCallback != null) {
                postExecutionCallback.invoke(new PostExecuteCommandEventArgs(sql, this, affectCount, ex));
            }
            throw ex;
        }
        return affectCount;
    }


    /**
     * 指示当前存储提供程序在该对象类型与选项下是否支持批量插入
     * 返回false时上层走降级路径(逐对象单条插入) 不视为错误
     *
     * @param objectType 对象类型
     * @param options    批量插入选项
     * @return 支持时为true
     */
    @Override
    public boolean supportsBatchInsert(ObjectType objectType, BatchInsertOptions options) {
        EDataSource sourceType = this.sqlExecutor.getSourceType();
        //Oracle第一批不做多行VALUES与多语句批量
        if (sourceType == EDataSource.Oracle || sourceType == EDataSource.Oledb ||
                sourceType == EDataSource.Other) return false;
        //PerRow在SqlServer上无法把OUTPUT串成独立语句 走降级
        if (options != null && options.getIdentityRetrieval() == EIdentityRetrieval.PerRow &&
                !IdentityRetriever.supportsPerRowInCommand(sourceType)) return false;
        return true;
    }

    /**
     * 执行批量插入
     *
     * @param objectType           对象类型 批次内所有对象的类型必须完全相同
     * @param objects              要插入的对象集合
     * @param options              批量插入选项
     * @param preexecutionCallback 执行存储指令前回调的方法
     * @param postexecutionCallback 执行存储指令后回调的方法
     * @return 批量插入结果
     */
    @Override
    public BatchInsertResult batchInsert(ObjectType objectType, List<Object> objects, BatchInsertOptions options,
                                         ActionWithOneArg<PreExecuteCommandEventArgs> preexecutionCallback,
                                         ActionWithOneArg<PostExecuteCommandEventArgs> postexecutionCallback) {
        if (objects == null || objects.isEmpty()) return BatchInsertResult.getEmpty();
        if (options == null) options = BatchInsertOptions.getDefault();

        EDataSource sourceType = this.sqlExecutor.getSourceType();
        //能力检查:上层应先调supportsBatchInsert 这里再兜一次 防止误用
        if (!this.supportsBatchInsert(objectType, options))
            throw new UnsupportedOperationException(sourceType + "在该选项下不支持批量插入,应走降级路径.");

        BatchInsertMetadata metadata = BatchInsertMetadata.create(objectType);
        if (metadata.getColumns().isEmpty())
            throw new IllegalStateException(objectType.getName() + "没有可参与插入的字段.");

        boolean needIdentity = metadata.getHasSelfIncreasedKey() &&
                options.getIdentityRetrieval() != EIdentityRetrieval.None;
        boolean isPerRow = options.getIdentityRetrieval() == EIdentityRetrieval.PerRow;
        int rowsPerChunk = BatchInsertChunkSizeResolver.resolve(sourceType, metadata.getColumns().size(),
                options.getMaxRowsPerStatement());

        List<String> columns = new ArrayList<>(metadata.getColumns().size());
        for (int i = 0; i < metadata.getColumns().size(); i++)
            columns.add(metadata.getColumns().get(i).getTargetField());

        int affected = 0;
        List<Object> identities = new ArrayList<>();
        for (int offset = 0; offset < objects.size(); offset += rowsPerChunk) {
            int chunkCount = Math.min(rowsPerChunk, objects.size() - offset);
            List<IFieldSetter[]> rows = new ArrayList<>(chunkCount);
            for (int i = 0; i < chunkCount; i++) {
                Object obj = objects.get(offset + i);
                IFieldSetter[] setters = new IFieldSetter[metadata.getColumns().size()];
                for (int j = 0; j < metadata.getColumns().size(); j++) {
                    Object value = metadata.getColumns().get(j).getValueGetter().apply(obj);
                    setters[j] = SqlUtils.getFieldSetter(value == null ? null : value.getClass(),
                            metadata.getColumns().get(j).getTargetField(), value, false, "");
                }
                rows.add(setters);
            }

            String returningColumn = needIdentity && !isPerRow && IdentityRetriever.supportsExact(sourceType)
                    ? metadata.getKeyTargetField() : null;
            SqlBase sql = isPerRow
                    ? new PerRowBatchInsertSql(metadata.getTargetTable(), columns, rows,
                    IdentityRetriever.perRowIdentitySql(sourceType))
                    : new BatchInsertSql(metadata.getTargetTable(), columns, rows, returningColumn);

            if (preexecutionCallback != null)
                preexecutionCallback.invoke(new PreExecuteCommandEventArgs(sql, this));
            StopWatch watch = new StopWatch();
            watch.start();
            try {
                ObjectReferencePack<List<DataParameter>> sqlParameters = new ObjectReferencePack<>();
                sqlParameters.realValue = new ArrayList<>();
                String sqlStr = sql.toSql(sourceType, sqlParameters, this.sqlExecutor.createParameterCreator());
                DataParameter[] parameters = sqlParameters.realValue.toArray(new DataParameter[0]);

                if (isPerRow) {
                    //逐行执行:每行一条INSERT后立即取该行标识(JDBC驱动不支持同命令多语句)
                    for (int r = 0; r < chunkCount; r++) {
                        List<IFieldSetter[]> singleRow = new ArrayList<>(1);
                        singleRow.add(rows.get(r));
                        BatchInsertSql rowSql = new BatchInsertSql(metadata.getTargetTable(), columns, singleRow,
                                null);
                        ObjectReferencePack<List<DataParameter>> rowParameters = new ObjectReferencePack<>();
                        rowParameters.realValue = new ArrayList<>();
                        String rowSqlStr = rowSql.toSql(sourceType, rowParameters,
                                this.sqlExecutor.createParameterCreator());
                        this.sqlExecutor.execute(rowSqlStr, rowParameters.realValue.toArray(new DataParameter[0]));
                        Object identity = this.sqlExecutor.executeScalar(
                                IdentityRetriever.lastIdentitySql(sourceType), new DataParameter[0]);
                        identities.add(IdentityRetriever.convert(identity, metadata.getKeyType()));
                        affected++;
                    }
                } else if (returningColumn != null) {
                    try {
                        //OUTPUT/RETURNING 精确取回每一行的标识
                        ResultSet reader = this.sqlExecutor.executeReader(sqlStr, parameters);
                        try {
                            while (reader.next())
                                identities.add(IdentityRetriever.convert(reader.getObject(1),
                                        metadata.getKeyType()));
                        } finally {
                            try {
                                reader.close();
                            } catch (SQLException ignored) {
                            }
                        }
                        affected += chunkCount;
                    } catch (SQLException ex) {
                        if (sourceType != EDataSource.Sqlite) throw ex;
                        //旧版Sqlite不支持RETURNING:退回算术反推 重新执行一次插入
                        affected += this.sqlExecutor.execute(sqlStr, parameters);
                        identities.addAll(IdentityRetriever.buildByArithmetic(sourceType,
                                this.sqlExecutor.executeScalar(IdentityRetriever.lastIdentitySql(sourceType),
                                        new DataParameter[0]), affected, metadata.getKeyType()));
                    }
                } else {
                    affected += this.sqlExecutor.execute(sqlStr, parameters);
                    if (needIdentity && IdentityRetriever.supportsArithmetic(sourceType))
                        identities.addAll(IdentityRetriever.buildByArithmetic(sourceType,
                                this.sqlExecutor.executeScalar(IdentityRetriever.lastIdentitySql(sourceType),
                                        new DataParameter[0]), chunkCount, metadata.getKeyType()));
                }

                watch.stop();
                if (postexecutionCallback != null)
                    postexecutionCallback.invoke(new PostExecuteCommandEventArgs(sql, this, chunkCount, null));
            } catch (Exception ex) {
                watch.stop();
                if (postexecutionCallback != null)
                    postexecutionCallback.invoke(new PostExecuteCommandEventArgs(sql, this, 0, ex));
                if (ex instanceof RuntimeException) throw (RuntimeException) ex;
                throw new RuntimeException(ex);
            }
        }

        if (needIdentity && identities.size() != objects.size())
            throw new IllegalStateException("批量插入取回的标识数量" + identities.size() +
                    "与对象数量" + objects.size() + "不一致,无法回填主键.");

        return new BatchInsertResult(affected, identities);
    }

    /**
     * 为指定的查询生成运算管道
     *
     * @param query             要执行的查询
     * @param complement        返回后续查询（或称后续链）
     * @param complementBuilder 返回用于生成补充运算管道的生成器
     * @return 操作执行器
     */
    @Override
    public OpExecutor generatePipeline(QueryOp query, ObjectReferencePack<QueryOp> complement, ObjectReferencePack<OopPipelineBuilder> complementBuilder) {
        //创建查询运算符管道
        RopPipelineBuilder builder = new RopPipelineBuilder(query == null ? null : query.getModel(), this.sqlExecutor.getSourceType());
        if (query != null)
            query.accept(builder);
        complement.realValue = builder.getOutArgument();
        complementBuilder.realValue = new ComplementaryPipelineBuilder();
        return builder.getPipeline();
    }

    /**
     * 执行运算管道
     *
     * @param pipeline              要执行的运算管道
     * @param resultIncluding       指定由运算管道加载的对象须包含的引用（相对于结果类型），必须是同构的
     * @param attachObject          用于在对象上下文中附加对象的委托
     * @param preExecutionCallback  一个委托，代表在执行存储指令（如SQL语句）前回调的方法
     * @param postExecutionCallback 一个委托，代表在执行存储指令（如SQL语句）后回调的方法
     * @param attachRoot            是否作为根对象附加
     * @return 执行结果
     */
    @Override
    public Object executePipeline(OpExecutor pipeline, AssociationTree resultIncluding, IAttachObject attachObject, ActionWithOneArg<QueryEventArgs> preExecutionCallback, ActionWithOneArg<QueryEventArgs> postExecutionCallback, boolean attachRoot) {
        //（1）实例化RopContext，将参数including作为初始包含树；
        //（2）执行运算管道，然后从关系运算上下文取出QuerySql，执行Sql语句；
        //（3）使用结果读取器（Query.Rop.ResultReader）工厂生产相应读取器，从Sql执行结果中读取对象实例，参见顺序图“Rop/查询执行器/执行查询”。
        if (pipeline instanceof RopExecutor) {
            RopExecutor ropExecutor = (RopExecutor) pipeline;
            RopContext ropContext = new RopContext(ropExecutor.getQueryOp().getSourceType(), ropExecutor.getQueryOp().getModel(), this.sqlExecutor.getSourceType(), resultIncluding, null);
            ropExecutor.execute(ropContext);

            //查询结果的sql对象
            QuerySql resultSql = ropContext.getResultSql();
            if (preExecutionCallback != null) {
                QueryContext context = new QueryContext(ropExecutor.getQueryOp(), null);
                context.setCommand(resultSql);
                preExecutionCallback.invoke(new QueryEventArgs(this, context));
            }

            ObjectReferencePack<List<DataParameter>> sqlParameters = new ObjectReferencePack<>();
            sqlParameters.realValue = new ArrayList<>();
            //生成sql语句
            String sql = resultSql.toSql(this.sqlExecutor.getSourceType(), sqlParameters, this.sqlExecutor.createParameterCreator());
            //查询结果是否为枚举
            boolean isEnum = ropContext.getResultIsEnum();
            Iterable<?> objs = null;
            Object result = null;
            StopWatch watch = new StopWatch();
            if (isEnum) {
                ResultReaderFactory resultReaderFactory = new ResultReaderFactory();

                //获取表达式树
                AssociationTree includingTree = ropContext.getIncluding();
                //获取查询结果类型
                TypeBase resultType = ropContext.getResultModelType();
                watch.start();

                try {
                    ResultSet dr = this.sqlExecutor.executeReader(sql, sqlParameters.realValue.toArray(new DataParameter[0]));
                    watch.stop();
                    if (postExecutionCallback != null) {
                        QueryContext context = new QueryContext(ropExecutor.getQueryOp(), null);
                        context.setCommand(resultSql);
                        context.setTimeConsumed((int) watch.getTime(TimeUnit.MILLISECONDS));
                        postExecutionCallback.invoke(new QueryEventArgs(this, context));
                    }
                    objs = resultReaderFactory.create(dr, resultType, includingTree, attachObject, true, this.sqlExecutor);
                } catch (Exception ex) {
                    if (ex.getCause() instanceof SQLException) {
                        this.releaseResource();
                    }
                    watch.stop();
                    if (postExecutionCallback != null) {
                        QueryContext context = new QueryContext(ropExecutor.getQueryOp(), null);
                        context.setTimeConsumed((int) watch.getTime(TimeUnit.MILLISECONDS));
                        context.setException(ex);
                        context.setCommand(resultSql);
                        context.setHasCanceled(true);
                        postExecutionCallback.invoke(new QueryEventArgs(this, context));
                    }
                    throw ex;
                }

            } else {
                watch.start();
                try {
                    result = this.sqlExecutor.executeScalar(sql, sqlParameters.realValue.toArray(new DataParameter[0]));
                    watch.stop();
                    if (postExecutionCallback != null) {
                        QueryContext context = new QueryContext(ropExecutor.getQueryOp(), null);
                        context.setTimeConsumed((int) watch.getTime(TimeUnit.MILLISECONDS));
                        context.setCommand(resultSql);
                        postExecutionCallback.invoke(new QueryEventArgs(this, context));
                    }
                } catch (Exception ex) {
                    watch.stop();
                    if (postExecutionCallback != null) {
                        QueryContext context = new QueryContext(ropExecutor.getQueryOp(), null);
                        context.setHasCanceled(true);
                        context.setCommand(resultSql);
                        context.setTimeConsumed((int) watch.getTime(TimeUnit.MILLISECONDS));
                        context.setException(ex);
                        postExecutionCallback.invoke(new QueryEventArgs(this, context));
                    }
                    throw ex;
                }
            }

            if (objs == null)
                return result;
            else
                return objs;
        }

        return null;
    }

    /**
     * 向受事务基础结构支持的事务登记
     */
    @Override
    public void enlistTransaction() {
        this.sqlExecutor.enlistTransaction();
        this.transactionBegun = true;
    }

    /**
     * 开始本地事务
     */
    @Override
    public void beginTransaction() {
        this.beginTransaction(EIsolationLevel.TRANSACTION_READ_COMMITTED);
    }

    /**
     * 开始本地事务
     *
     * @param isolationLevel 事务隔离级别
     */
    @Override
    public void beginTransaction(EIsolationLevel isolationLevel) {
        this.sqlExecutor.beginTransaction(isolationLevel);
        this.transactionBegun = true;
    }

    /**
     * 提交本地事务
     */
    @Override
    public void commitTransaction() {
        this.sqlExecutor.commitTransaction();
        this.transactionBegun = false;
    }

    /**
     * 回滚本地事务
     */
    @Override
    public void rollbackTransaction() {
        this.sqlExecutor.rollbackTransaction();
        this.transactionBegun = false;
    }

    /**
     * 根据过滤表达式生成源和条件
     *
     * @param filterExpression 过滤表达式
     * @param model            对象数据模型
     * @param source           解析出的对象源
     * @param finalCriteria    解析出的条件
     */
    private void getSourceAndCriteria(LambdaExpression filterExpression, ObjectDataModel model, ObjectReferencePack<ISource> source, ObjectReferencePack<ICriteria> finalCriteria, Class<?> clazz) {

        List<ParameterExpression> parameterExpressionList = Arrays.stream(filterExpression.getParameters()).filter(ParameterExpression::getIsHost).collect(Collectors.toList());
        if (!parameterExpressionList.isEmpty())
            clazz = parameterExpressionList.get(0).getType();
        //构造当前类型的Rop查询
        RopContext context = new RopContext(clazz, model, this.sqlExecutor.getSourceType(), null, null);
        //处理条件
        SubTreeEvaluator tree = new SubTreeEvaluator(filterExpression);
        CriteriaExpressionParser criteriaParser = new CriteriaExpressionParser(model, tree, this.sqlExecutor.getSourceType(), null);
        ICriteria criteria = criteriaParser.parse(filterExpression);
        //用Where执行器解析
        WhereExecutor whereExecutor = new WhereExecutor(filterExpression, criteria, null);
        whereExecutor.execute(context);

        source.realValue = context.getResultSql().getSource();
        finalCriteria.realValue = context.getResultSql().getCriteria();
    }
}
