package io.obase.test.core.association;

import io.obase.core.saving.BatchInsertOptions;
import io.obase.core.saving.EIdentityRetrieval;
import io.obase.providers.sql.EDataSource;
import io.obase.test.ConfigSetUp;
import io.obase.test.ContextUtils;
import io.obase.test.configuration.TestCaseSourceConfigurationManager;
import io.obase.test.domain.association.Question;
import io.obase.test.domain.association.QuestionOption;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ArgumentsSource;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 有关联对象的批量插入导入场景测试
 * 3000道试题 每题4个选项:先批量插入试题并回填主键 再给选项设置试题主键后插入选项
 */
@ExtendWith(ConfigSetUp.class)
public class BatchInsertImportScenarioTest {

    /**
     * 试题数量
     */
    private static final int QUESTION_COUNT = 3000;

    /**
     * 每题选项数量
     */
    private static final int OPTIONS_PER_QUESTION = 4;

    /**
     * 清理冗余数据
     */
    @BeforeAll
    public static void beforeAll() {
        cleanup();
    }

    /**
     * 清理数据
     */
    @AfterAll
    public static void afterAll() {
        cleanup();
    }

    /**
     * 清理测试数据
     */
    private static void cleanup() {
        for (var dataSource : TestCaseSourceConfigurationManager.getDataSources()) {
            var context = ContextUtils.createContext(dataSource);
            context.createSet(QuestionOption.class).delete(p -> p.getId() > 0, QuestionOption.class);
            context.createSet(Question.class).delete(p -> p.getId() > 0, Question.class);
            context.createSet(Question.class).delete(p -> p.getImportBatchNo() != null, Question.class);
        }
    }

    /**
     * 清空本夹具的两张表
     *
     * @param context 对象上下文
     */
    private static void clearTables(io.obase.core.ObjectContext context) {
        context.createSet(QuestionOption.class).delete(p -> p.getId() > 0, QuestionOption.class);
        context.createSet(Question.class).delete(p -> p.getId() > 0, Question.class);
    }

    /**
     * 两阶段导入:先批量插入试题并回填主键 再用原实例给选项设外键后插入选项
     */
    @ParameterizedTest
    @ArgumentsSource(TestCaseSourceConfigurationManager.class)
    public void importQuestionsAndOptionsTwoPhasesTest(EDataSource dataSource) {
        var context = ContextUtils.createContext(dataSource);
        clearTables(context);
        String batchNo = UUID.randomUUID().toString().replace("-", "");
        List<Question> questions = buildQuestions(QUESTION_COUNT, batchNo);

        //整体原子性:两阶段共用一个外层事务
        context.beginTransaction();

        //阶段一:主表批量插入 并要求回填主键
        BatchInsertOptions questionOptions = new BatchInsertOptions();
        questionOptions.setIdentityRetrieval(EIdentityRetrieval.Auto);
        context.createSet(Question.class).insertRange(questions, questionOptions);
        context.saveChanges();

        //回填后直接用原实例给子对象设外键
        assertTrue(questions.stream().allMatch(p -> p.getId() > 0));
        assertEquals(questions.size(), questions.stream().map(Question::getId).distinct().count());

        //阶段二:从表批量插入 外键来自回填的主键
        List<QuestionOption> options = new ArrayList<>(QUESTION_COUNT * OPTIONS_PER_QUESTION);
        String[] keys = new String[]{"A", "B", "C", "D"};
        for (Question question : questions) {
            for (String key : keys) {
                QuestionOption option = new QuestionOption();
                option.setQuestionId(question.getId());
                option.setOptionKey(key);
                option.setContent(question.getQuestionNo() + "-" + key);
                options.add(option);
            }
        }

        context.createSet(QuestionOption.class).insertRange(options);
        context.saveChanges();
        context.commit();

        //校验主表数量
        assertEquals(QUESTION_COUNT,
                context.createSet(Question.class).count(p -> p.getImportBatchNo().equals(batchNo)));
        //校验从表数量
        assertEquals(QUESTION_COUNT * OPTIONS_PER_QUESTION,
                context.createSet(QuestionOption.class).count(p -> p.getId() > 0));
        //第一题与最后一题各4个选项 且外键正确
        int firstId = questions.get(0).getId();
        int lastId = questions.get(questions.size() - 1).getId();
        List<QuestionOption> firstOptions = context.createSet(QuestionOption.class)
                .filter(p -> p.getQuestionId() == firstId).toList();
        assertEquals(OPTIONS_PER_QUESTION, firstOptions.size());
        assertEquals(java.util.Arrays.asList("A", "B", "C", "D"),
                firstOptions.stream().map(QuestionOption::getOptionKey).sorted().collect(Collectors.toList()));
        assertEquals(OPTIONS_PER_QUESTION,
                context.createSet(QuestionOption.class).count(p -> p.getQuestionId() == lastId));
        //没有外键为0的孤儿选项
        assertEquals(0, context.createSet(QuestionOption.class).count(p -> p.getQuestionId() == 0));
    }

    /**
     * 兜底路径:主表不回填主键 落库后按批号回读 再用回读实例建关联
     */
    @ParameterizedTest
    @ArgumentsSource(TestCaseSourceConfigurationManager.class)
    public void importFallbackByReadBackNoneRetrievalTest(EDataSource dataSource) {
        var context = ContextUtils.createContext(dataSource);
        clearTables(context);
        String batchNo = UUID.randomUUID().toString().replace("-", "");
        final int count = 100;
        List<Question> questions = buildQuestions(count, batchNo);

        //阶段一:不回填
        context.createSet(Question.class).insertRange(questions);
        context.saveChanges();
        assertTrue(questions.stream().allMatch(p -> p.getId() == 0));

        //回读:拿到带主键的实例
        List<Question> saved = context.createSet(Question.class)
                .filter(p -> p.getImportBatchNo().equals(batchNo)).toList();
        assertEquals(count, saved.size());
        java.util.Map<String, Question> byNo = saved.stream()
                .collect(Collectors.toMap(Question::getQuestionNo, p -> p));

        //用回读实例建关联
        List<QuestionOption> options = new ArrayList<>();
        for (Question question : questions) {
            Question readBack = byNo.get(question.getQuestionNo());
            assertTrue(readBack.getId() > 0);
            for (int i = 0; i < OPTIONS_PER_QUESTION; i++) {
                QuestionOption option = new QuestionOption();
                option.setQuestionId(readBack.getId());
                option.setOptionKey(String.valueOf(i));
                option.setContent(question.getQuestionNo() + "-" + i);
                options.add(option);
            }
        }

        context.createSet(QuestionOption.class).insertRange(options);
        context.saveChanges();

        //校验外键指向真实主键
        int sampleId = byNo.values().iterator().next().getId();
        assertEquals(OPTIONS_PER_QUESTION,
                context.createSet(QuestionOption.class).count(p -> p.getQuestionId() == sampleId));
        assertEquals(0, context.createSet(QuestionOption.class).count(p -> p.getQuestionId() == 0));
    }

    /**
     * 构造试题
     *
     * @param count   数量
     * @param batchNo 批号
     * @return 试题集合
     */
    private static List<Question> buildQuestions(int count, String batchNo) {
        List<Question> questions = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            Question question = new Question();
            question.setQuestionNo("Q" + i + "-" + batchNo.substring(0, 8));
            question.setTitle("第" + i + "题");
            question.setImportBatchNo(batchNo);
            questions.add(question);
        }
        return questions;
    }
}
