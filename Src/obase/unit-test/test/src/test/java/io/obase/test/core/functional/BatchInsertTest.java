package io.obase.test.core.functional;

import io.obase.core.saving.BatchInsertOptions;
import io.obase.core.saving.EIdentityRetrieval;
import io.obase.providers.sql.EDataSource;
import io.obase.test.ConfigSetUp;
import io.obase.test.ContextUtils;
import io.obase.test.configuration.TestCaseSourceConfigurationManager;
import io.obase.test.domain.association.Question;
import io.obase.test.domain.association.QuestionOption;
import io.obase.test.domain.functional.ContactDetail;
import io.obase.test.domain.functional.ContactPerson;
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
 * 批量插入的基础行为测试:登记时机 不跟踪 标识取回与回填 防重复插入 事务与复杂属性
 */
@ExtendWith(ConfigSetUp.class)
public class BatchInsertTest {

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
     * 清理批量插入写入的数据
     */
    private static void cleanup() {
        for (var dataSource : TestCaseSourceConfigurationManager.getDataSources()) {
            var context = ContextUtils.createContext(dataSource);
            context.createSet(Question.class).delete(p -> p.getImportBatchNo() != null, Question.class);
            context.createSet(QuestionOption.class).delete(p -> p.getId() > 0, QuestionOption.class);
            context.createSet(ContactPerson.class).delete(p -> p.getId() > 0, ContactPerson.class);
        }
    }

    /**
     * 登记后 saveChanges前不写库;saveChanges后写入且再次保存不会重复插入(不跟踪)
     */
    @ParameterizedTest
    @ArgumentsSource(TestCaseSourceConfigurationManager.class)
    public void insertRangeNotExecutedUntilSaveChangesAndNotTrackedTest(EDataSource dataSource) {
        var context = ContextUtils.createContext(dataSource);
        String batchNo = UUID.randomUUID().toString().replace("-", "");
        List<Question> questions = buildQuestions(3, batchNo);

        context.createSet(Question.class).insertRange(questions);

        //登记后 尚未写库
        assertEquals(0, context.createSet(Question.class).count(p -> p.getImportBatchNo().equals(batchNo)));

        context.saveChanges();

        //写入3行
        assertEquals(3, context.createSet(Question.class).count(p -> p.getImportBatchNo().equals(batchNo)));

        //不进入对象仓 再次保存不会重复插入
        context.saveChanges();
        assertEquals(3, context.createSet(Question.class).count(p -> p.getImportBatchNo().equals(batchNo)));
    }

    /**
     * 默认None:不取回也不回填自增标识
     */
    @ParameterizedTest
    @ArgumentsSource(TestCaseSourceConfigurationManager.class)
    public void insertRangeDefaultOptionsDoesNotBackfillIdentityTest(EDataSource dataSource) {
        var context = ContextUtils.createContext(dataSource);
        String batchNo = UUID.randomUUID().toString().replace("-", "");
        List<Question> questions = buildQuestions(3, batchNo);

        context.createSet(Question.class).insertRange(questions);
        context.saveChanges();

        assertTrue(questions.stream().allMatch(p -> p.getId() == 0));
        assertEquals(3, context.createSet(Question.class).count(p -> p.getImportBatchNo().equals(batchNo)));
    }

    /**
     * Auto:取回并回填自增标识 且回填值与库中实际值一致
     */
    @ParameterizedTest
    @ArgumentsSource(TestCaseSourceConfigurationManager.class)
    public void insertRangeIdentityAutoBackfillsIdentityTest(EDataSource dataSource) {
        var context = ContextUtils.createContext(dataSource);
        String batchNo = UUID.randomUUID().toString().replace("-", "");
        List<Question> questions = buildQuestions(10, batchNo);

        BatchInsertOptions options = new BatchInsertOptions();
        options.setIdentityRetrieval(EIdentityRetrieval.Auto);
        context.createSet(Question.class).insertRange(questions, options);
        context.saveChanges();

        assertTrue(questions.stream().allMatch(p -> p.getId() > 0));
        assertEquals(questions.size(), questions.stream().map(Question::getId).distinct().count());

        List<Integer> savedIds = context.createSet(Question.class)
                .filter(p -> p.getImportBatchNo().equals(batchNo))
                .sorted(p -> p.getId())
                .toList()
                .stream().map(Question::getId).collect(Collectors.toList());
        List<Integer> backfilledIds = questions.stream().map(Question::getId).sorted().collect(Collectors.toList());
        assertEquals(backfilledIds, savedIds);
    }

    /**
     * PerRow:逐行取回并回填(SqlServer走降级 同样回填)
     */
    @ParameterizedTest
    @ArgumentsSource(TestCaseSourceConfigurationManager.class)
    public void insertRangeIdentityPerRowBackfillsIdentityTest(EDataSource dataSource) {
        var context = ContextUtils.createContext(dataSource);
        String batchNo = UUID.randomUUID().toString().replace("-", "");
        List<Question> questions = buildQuestions(5, batchNo);

        BatchInsertOptions options = new BatchInsertOptions();
        options.setIdentityRetrieval(EIdentityRetrieval.PerRow);
        context.createSet(Question.class).insertRange(questions, options);
        context.saveChanges();

        assertTrue(questions.stream().allMatch(p -> p.getId() > 0));
        assertEquals(questions.size(), questions.stream().map(Question::getId).distinct().count());
    }

    /**
     * 先attach再批量登记 同一次saveChanges只写入一行
     */
    @ParameterizedTest
    @ArgumentsSource(TestCaseSourceConfigurationManager.class)
    public void insertRangeAttachFirstWritesOnceTest(EDataSource dataSource) {
        var context = ContextUtils.createContext(dataSource);
        String batchNo = UUID.randomUUID().toString().replace("-", "");
        Question question = buildQuestions(1, batchNo).get(0);

        context.attach(question);
        List<Question> list = new ArrayList<>();
        list.add(question);
        context.createSet(Question.class).insertRange(list);
        context.saveChanges();

        assertEquals(1, context.createSet(Question.class).count(p -> p.getImportBatchNo().equals(batchNo)));
    }

    /**
     * 同一实例重复登记 只写入一行
     */
    @ParameterizedTest
    @ArgumentsSource(TestCaseSourceConfigurationManager.class)
    public void insertRangeSameInstanceTwiceWritesOnceTest(EDataSource dataSource) {
        var context = ContextUtils.createContext(dataSource);
        String batchNo = UUID.randomUUID().toString().replace("-", "");
        Question question = buildQuestions(1, batchNo).get(0);
        List<Question> list = new ArrayList<>();
        list.add(question);

        context.createSet(Question.class).insertRange(list);
        context.createSet(Question.class).insertRange(list);
        context.saveChanges();

        assertEquals(1, context.createSet(Question.class).count(p -> p.getImportBatchNo().equals(batchNo)));
    }

    /**
     * 批量写入后再attach同一实例 抛IllegalStateException
     */
    @ParameterizedTest
    @ArgumentsSource(TestCaseSourceConfigurationManager.class)
    public void insertRangeThenAttachThrowsTest(EDataSource dataSource) {
        var context = ContextUtils.createContext(dataSource);
        String batchNo = UUID.randomUUID().toString().replace("-", "");
        Question question = buildQuestions(1, batchNo).get(0);
        List<Question> list = new ArrayList<>();
        list.add(question);

        context.createSet(Question.class).insertRange(list);
        context.saveChanges();

        assertThrows(IllegalStateException.class, () -> context.attach(question));
    }

    /**
     * Auto回填后 用另一个实例承载同一标识attach 也抛出
     */
    @ParameterizedTest
    @ArgumentsSource(TestCaseSourceConfigurationManager.class)
    public void insertRangeOtherInstanceSameKeyThrowsTest(EDataSource dataSource) {
        var context = ContextUtils.createContext(dataSource);
        String batchNo = UUID.randomUUID().toString().replace("-", "");
        Question question = buildQuestions(1, batchNo).get(0);
        List<Question> list = new ArrayList<>();
        list.add(question);

        BatchInsertOptions options = new BatchInsertOptions();
        options.setIdentityRetrieval(EIdentityRetrieval.Auto);
        context.createSet(Question.class).insertRange(list, options);
        context.saveChanges();

        Question sameKey = new Question();
        sameKey.setId(question.getId());
        sameKey.setQuestionNo("OTHER");
        sameKey.setTitle("另一个实例");
        assertThrows(IllegalStateException.class, () -> context.attach(sameKey));
    }

    /**
     * 外层事务回滚后不落库;clearPendingBatchInserts后不再执行
     */
    @ParameterizedTest
    @ArgumentsSource(TestCaseSourceConfigurationManager.class)
    public void insertRangeRollbackDoesNotPersistAndClearStopsExecutionTest(EDataSource dataSource) {
        var context = ContextUtils.createContext(dataSource);
        String batchNo = UUID.randomUUID().toString().replace("-", "");

        context.beginTransaction();
        context.createSet(Question.class).insertRange(buildQuestions(2, batchNo));
        context.saveChanges();
        context.rollbackTransaction();

        //回滚后不落库
        assertEquals(0, context.createSet(Question.class).count(p -> p.getImportBatchNo().equals(batchNo)));

        //清空后再次保存不执行
        context.createSet(Question.class).insertRange(buildQuestions(2, batchNo));
        context.clearPendingBatchInserts();
        context.saveChanges();
        assertEquals(0, context.createSet(Question.class).count(p -> p.getImportBatchNo().equals(batchNo)));
    }

    /**
     * 批量插入复杂属性为空的实体 与单条路径一致地写入空值
     */
    @ParameterizedTest
    @ArgumentsSource(TestCaseSourceConfigurationManager.class)
    public void insertRangeComplexAttributeNullWritesNullTest(EDataSource dataSource) {
        var context = ContextUtils.createContext(dataSource);

        ContactPerson empty = new ContactPerson();
        empty.setName("批量空复杂属性");
        ContactPerson valued = new ContactPerson();
        valued.setName("批量含复杂属性");
        ContactDetail detail = new ContactDetail();
        detail.setStreet("批量街");
        detail.setCity("批量市");
        detail.setPostcode("100000");
        valued.setContact(detail);

        List<ContactPerson> persons = new ArrayList<>();
        persons.add(empty);
        persons.add(valued);
        context.createSet(ContactPerson.class).insertRange(persons);
        context.saveChanges();

        List<ContactPerson> saved = context.createSet(ContactPerson.class)
                .filter(p -> p.getName().startsWith("批量"))
                .sorted(p -> p.getName())
                .toList();
        assertEquals(2, saved.size());
        ContactPerson nullPerson = saved.stream().filter(p -> p.getName().equals("批量空复杂属性")).findFirst().orElse(null);
        assertNotNull(nullPerson);
        assertTrue(nullPerson.getContact() == null || (nullPerson.getContact().getStreet() == null &&
                nullPerson.getContact().getCity() == null && nullPerson.getContact().getPostcode() == null));
        ContactPerson valuePerson = saved.stream().filter(p -> p.getName().equals("批量含复杂属性")).findFirst().orElse(null);
        assertNotNull(valuePerson);
        assertNotNull(valuePerson.getContact());
        assertEquals("批量街", valuePerson.getContact().getStreet());
    }

    /**
     * 自定义每语句行数上限时 按上限分块并正确插入
     */
    @ParameterizedTest
    @ArgumentsSource(TestCaseSourceConfigurationManager.class)
    public void insertRangeMaxRowsPerStatementTest(EDataSource dataSource) {
        var context = ContextUtils.createContext(dataSource);
        String batchNo = UUID.randomUUID().toString().replace("-", "");
        List<Question> questions = buildQuestions(10, batchNo);

        //每语句只允许2行 分块规则应接受该上限
        BatchInsertOptions options = new BatchInsertOptions();
        options.setMaxRowsPerStatement(2);
        context.createSet(Question.class).insertRange(questions, options);
        context.saveChanges();

        assertEquals(10, context.createSet(Question.class).count(p -> p.getImportBatchNo().equals(batchNo)));
    }

    /**
     * 构造测试数据
     *
     * @param count   数量
     * @param batchNo 批号
     * @return 测试数据
     */
    private static List<Question> buildQuestions(int count, String batchNo) {
        List<Question> questions = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            Question question = new Question();
            question.setQuestionNo("BQ" + i + "-" + batchNo.substring(0, 8));
            question.setTitle("批量插入试题-" + i);
            question.setImportBatchNo(batchNo);
            questions.add(question);
        }
        return questions;
    }
}
