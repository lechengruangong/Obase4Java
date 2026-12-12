package io.obase.core.saving;

/**
 * 批量插入的选项
 */
public class BatchInsertOptions {

    /**
     * 每一条插入语句允许的最大行数 小于等于0时按数据源默认值分块
     */
    private int maxRowsPerStatement;

    /**
     * 自增标识的取回方式 默认不取回也不回填
     */
    private EIdentityRetrieval identityRetrieval = EIdentityRetrieval.None;

    /**
     * 获取一份默认选项:不限制每语句行数 不取回标识
     *
     * @return 默认选项
     */
    public static BatchInsertOptions getDefault() {
        return new BatchInsertOptions();
    }

    /**
     * 获取每一条插入语句允许的最大行数
     *
     * @return 每一条插入语句允许的最大行数
     */
    public int getMaxRowsPerStatement() {
        return this.maxRowsPerStatement;
    }

    /**
     * 设置每一条插入语句允许的最大行数
     *
     * @param maxRowsPerStatement 每一条插入语句允许的最大行数
     */
    public void setMaxRowsPerStatement(int maxRowsPerStatement) {
        this.maxRowsPerStatement = maxRowsPerStatement;
    }

    /**
     * 获取自增标识的取回方式
     *
     * @return 自增标识的取回方式
     */
    public EIdentityRetrieval getIdentityRetrieval() {
        return this.identityRetrieval;
    }

    /**
     * 设置自增标识的取回方式
     *
     * @param identityRetrieval 自增标识的取回方式
     */
    public void setIdentityRetrieval(EIdentityRetrieval identityRetrieval) {
        this.identityRetrieval = identityRetrieval;
    }
}
