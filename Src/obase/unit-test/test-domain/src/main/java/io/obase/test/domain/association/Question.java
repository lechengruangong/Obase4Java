package io.obase.test.domain.association;

/**
 * 试题
 */
public class Question {

    /**
     * 唯一标识 自增主键
     */
    private int id;

    /**
     * 试题编号 业务键
     */
    private String questionNo;

    /**
     * 题干
     */
    private String title;

    /**
     * 导入批号 用于兜底回读方案
     */
    private String importBatchNo;

    /**
     * 获取唯一标识
     *
     * @return 唯一标识
     */
    public int getId() {
        return this.id;
    }

    /**
     * 设置唯一标识
     *
     * @param id 唯一标识
     */
    public void setId(int id) {
        this.id = id;
    }

    /**
     * 获取试题编号
     *
     * @return 试题编号
     */
    public String getQuestionNo() {
        return this.questionNo;
    }

    /**
     * 设置试题编号
     *
     * @param questionNo 试题编号
     */
    public void setQuestionNo(String questionNo) {
        this.questionNo = questionNo;
    }

    /**
     * 获取题干
     *
     * @return 题干
     */
    public String getTitle() {
        return this.title;
    }

    /**
     * 设置题干
     *
     * @param title 题干
     */
    public void setTitle(String title) {
        this.title = title;
    }

    /**
     * 获取导入批号
     *
     * @return 导入批号
     */
    public String getImportBatchNo() {
        return this.importBatchNo;
    }

    /**
     * 设置导入批号
     *
     * @param importBatchNo 导入批号
     */
    public void setImportBatchNo(String importBatchNo) {
        this.importBatchNo = importBatchNo;
    }
}
