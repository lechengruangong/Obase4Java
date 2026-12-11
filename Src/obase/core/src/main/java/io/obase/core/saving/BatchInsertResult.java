package io.obase.core.saving;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 批量插入的结果:受影响行数与取回的标识
 */
public class BatchInsertResult {

    /**
     * 空结果
     */
    private static final BatchInsertResult EMPTY = new BatchInsertResult(0, null);

    /**
     * 受影响的行数
     */
    private final int affectedCount;

    /**
     * 取回的标识(按插入顺序)
     */
    private final List<Object> identities;

    /**
     * 创建批量插入结果实例
     *
     * @param affectedCount 受影响的行数
     */
    public BatchInsertResult(int affectedCount) {
        this(affectedCount, null);
    }

    /**
     * 创建批量插入结果实例
     *
     * @param affectedCount 受影响的行数
     * @param identities    取回的标识(按插入顺序) 未取回时为空集合
     */
    public BatchInsertResult(int affectedCount, List<Object> identities) {
        this.affectedCount = affectedCount;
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

        int affected = left.affectedCount + right.affectedCount;
        if (left.identities.isEmpty()) return new BatchInsertResult(affected, right.identities);
        if (right.identities.isEmpty()) return new BatchInsertResult(affected, left.identities);

        List<Object> identities = new ArrayList<>(left.identities.size() + right.identities.size());
        identities.addAll(left.identities);
        identities.addAll(right.identities);
        return new BatchInsertResult(affected, identities);
    }

    /**
     * 获取受影响的行数
     *
     * @return 受影响的行数
     */
    public int getAffectedCount() {
        return this.affectedCount;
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
