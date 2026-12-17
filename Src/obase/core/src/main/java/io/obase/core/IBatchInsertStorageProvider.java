package io.obase.core;

import io.obase.common.ActionWithOneArg;
import io.obase.core.mapping.pipeline.PostExecuteCommandEventArgs;
import io.obase.core.mapping.pipeline.PreExecuteCommandEventArgs;
import io.obase.core.odm.ObjectType;
import io.obase.core.saving.BatchInsertOptions;
import io.obase.core.saving.BatchInsertResult;

import java.util.List;

/**
 * 批量插入能力接口 存储提供程序实现此接口后 保存层会在支持时走批量路径 否则降级为逐对象单条插入
 */
public interface IBatchInsertStorageProvider {

    /**
     * 指示当前存储提供程序在该对象类型与选项下是否支持批量插入
     * 返回false时上层走降级路径(逐对象单条插入) 不视为错误
     *
     * @param objectType 对象类型
     * @param options    批量插入选项
     * @return 支持时为true 否则为false
     */
    boolean supportsBatchInsert(ObjectType objectType, BatchInsertOptions options);

    /**
     * 执行批量插入
     *
     * @param objectType          对象类型 批次内所有对象的类型必须完全相同
     * @param objects             要插入的对象集合
     * @param options             批量插入选项
     * @param preexecutionCallback 执行存储指令前回调的方法
     * @param postexecutionCallback 执行存储指令后回调的方法
     * @return 批量插入结果(受影响行数与取回的标识)
     */
    BatchInsertResult batchInsert(ObjectType objectType, List<Object> objects, BatchInsertOptions options,
                                  ActionWithOneArg<PreExecuteCommandEventArgs> preexecutionCallback,
                                  ActionWithOneArg<PostExecuteCommandEventArgs> postexecutionCallback);
}
