package io.obase.core.saving;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 批量插入的结果:取回的标识
 */
public class BatchInsertResult {

    /**
     * 空结果
     */
    private static final BatchInsertResult EMPTY = new BatchInsertResult(null);

    /**
     * 取回的标识(按插入顺序)
     */
    private final List<Object> identities;

    /**
     * 创建批量插入结果实例
     */
    public BatchInsertResult() {
        this(null);
    }

    /**
     * 创建批量插入结果实例
     *
     * @param identities 取回的标识(按插入顺序) 未取回时为空集合
     */
    public BatchInsertResult(List<Object> identities) {
        this.identities = identities == null ? Collections.<Object>emptyList() : identities;
    }

    /**
     * 获取一个空结果
     *
     * @return 空结果
     */
    public static BatchInsertResult getEmpty() {
        return EMPTY;
    }

    /**
     * 累加两个批量插入结果
     *
     * @param left  左操作数
     * @param right 右操作数
     * @return 累加后的结果
     */
    public static BatchInsertResult add(BatchInsertResult left, BatchInsertResult right) {
        if (left == null) return right == null ? EMPTY : right;
        if (right == null) return left;
        if (left.identities.isEmpty()) return right;
        if (right.identities.isEmpty()) return left;

        List<Object> identities = new ArrayList<>(left.identities.size() + right.identities.size());
        identities.addAll(left.identities);
        identities.addAll(right.identities);
        return new BatchInsertResult(identities);
    }

    /**
     * 获取取回的标识(按插入顺序)
     *
     * @return 取回的标识 未取回时为空集合
     */
    public List<Object> getIdentities() {
        return this.identities;
    }
}
