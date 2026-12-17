package io.obase.core.saving;

/**
 * 批量插入时自增标识的取回方式
 */
public enum EIdentityRetrieval {

    /**
     * 不取回也不回填 语句中不生成OUTPUT/RETURNING 也不额外查询 性能最好
     */
    None,

    /**
     * 多行插入后按数据源能力取回并回填到对象的键属性
     * SqlServer使用OUTPUT INSERTED PostgreSql/Sqlite使用RETURNING精确取回
     * MySql无精确取回能力 按LAST_INSERT_ID()首行语义反推(要求auto_increment_increment为1)
     */
    Auto,

    /**
     * 每行一条插入语句并逐行取回标识 标识逐行精确
     * 在MySql/PostgreSql/Sqlite上串成一条命令 仍只有一次往返
     * 在SqlServer上无法把OUTPUT串成独立语句 会降级为逐对象单条插入
     */
    PerRow
}
