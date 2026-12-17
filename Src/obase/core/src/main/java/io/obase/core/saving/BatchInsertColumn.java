package io.obase.core.saving;

import java.util.function.Function;

/**
 * 批量插入的列定义:目标字段名与取值方法
 */
public class BatchInsertColumn {

    /**
     * 目标字段名
     */
    private final String targetField;

    /**
     * 从对象上取该列值的方法
     */
    private final Function<Object, Object> valueGetter;

    /**
     * 创建批量插入的列定义
     *
     * @param targetField 目标字段名
     * @param valueGetter 从对象上取该列值的方法
     */
    public BatchInsertColumn(String targetField, Function<Object, Object> valueGetter) {
        this.targetField = targetField;
        this.valueGetter = valueGetter;
    }

    /**
     * 获取目标字段名
     *
     * @return 目标字段名
     */
    public String getTargetField() {
        return this.targetField;
    }

    /**
     * 获取从对象上取该列值的方法
     *
     * @return 从对象上取该列值的方法
     */
    public Function<Object, Object> getValueGetter() {
        return this.valueGetter;
    }
}
