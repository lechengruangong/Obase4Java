package io.obase.core.saving;

/**
 * 批量插入失败时定位对象下标的异常
 */
public class BatchInsertException extends RuntimeException {

    /**
     * 发生失败的对象在批次中的下标 未知时为-1
     */
    private final int objectIndex;

    /**
     * 创建批量插入异常实例
     *
     * @param message      异常消息
     * @param objectIndex  发生失败的对象在批次中的下标 未知时为-1
     * @param cause        内部异常
     */
    public BatchInsertException(String message, int objectIndex, Throwable cause) {
        super(message, cause);
        this.objectIndex = objectIndex;
    }

    /**
     * 获取发生失败的对象在批次中的下标
     *
     * @return 发生失败的对象在批次中的下标 未知时为-1
     */
    public int getObjectIndex() {
        return this.objectIndex;
    }
}
