package io.obase.test.domain.association;

/**
 * 试题选项 外键列在选项表自身
 */
public class QuestionOption {

    /**
     * 唯一标识 自增主键
     */
    private int id;

    /**
     * 所属试题的标识 外键
     */
    private int questionId;

    /**
     * 选项标识(A/B/C/D)
     */
    private String optionKey;

    /**
     * 选项内容
     */
    private String content;

    /**
     * 所属试题 导航属性
     */
    private Question question;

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
     * 获取所属试题的标识
     *
     * @return 所属试题的标识
     */
    public int getQuestionId() {
        return this.questionId;
    }

    /**
     * 设置所属试题的标识
     *
     * @param questionId 所属试题的标识
     */
    public void setQuestionId(int questionId) {
        this.questionId = questionId;
    }

    /**
     * 获取选项标识
     *
     * @return 选项标识
     */
    public String getOptionKey() {
        return this.optionKey;
    }

    /**
     * 设置选项标识
     *
     * @param optionKey 选项标识
     */
    public void setOptionKey(String optionKey) {
        this.optionKey = optionKey;
    }

    /**
     * 获取选项内容
     *
     * @return 选项内容
     */
    public String getContent() {
        return this.content;
    }

    /**
     * 设置选项内容
     *
     * @param content 选项内容
     */
    public void setContent(String content) {
        this.content = content;
    }

    /**
     * 获取所属试题
     *
     * @return 所属试题
     */
    public Question getQuestion() {
        return this.question;
    }

    /**
     * 设置所属试题
     *
     * @param question 所属试题
     */
    public void setQuestion(Question question) {
        this.question = question;
    }
}
