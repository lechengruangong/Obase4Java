package io.obase.test.core.simple;

import io.obase.providers.sql.EDataSource;
import io.obase.test.ConfigSetUp;
import io.obase.test.ContextUtils;
import io.obase.test.configuration.TestCaseSourceConfigurationManager;
import io.obase.test.domain.simpleType.JavaBean;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ArgumentsSource;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 无关联对象的批量插入测试:批量与普通插入的数据正确性 性能对比
 */
@ExtendWith(ConfigSetUp.class)
public class BatchInsertSimpleTypeTest {

    /**
     * 测试行数
     */
    private static final int ROW_COUNT = 1000;

    /**
     * 标识下界 与其他用例区分
     */
    private static final int KEY_BASE = 900000;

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
            context.createSet(JavaBean.class)
                    .delete(p -> p.getIntNumber() >= KEY_BASE && p.getIntNumber() < KEY_BASE + ROW_COUNT * 2,
                            JavaBean.class);
        }
    }

    /**
     * 批量插入与普通插入的数据正确性 并比较耗时
     */
    @ParameterizedTest
    @ArgumentsSource(TestCaseSourceConfigurationManager.class)
    public void insertRangeSingleTypeComparesPerformanceTest(EDataSource dataSource) {
        //清空本次范围的数据
        var cleanupContext = ContextUtils.createContext(dataSource);
        cleanupContext.createSet(JavaBean.class)
                .delete(p -> p.getIntNumber() >= KEY_BASE && p.getIntNumber() < KEY_BASE + ROW_COUNT * 2,
                        JavaBean.class);

        //普通插入:逐个attach后一次saveChanges
        List<JavaBean> normalBeans = buildBeans(ROW_COUNT);
        var normalContext = ContextUtils.createContext(dataSource);
        long normalStart = System.nanoTime();
        for (JavaBean bean : normalBeans) normalContext.attach(bean);
        normalContext.saveChanges();
        long normalElapsed = (System.nanoTime() - normalStart) / 1_000_000;

        assertEquals(ROW_COUNT, normalContext.createSet(JavaBean.class)
                .count(p -> p.getIntNumber() >= KEY_BASE && p.getIntNumber() < KEY_BASE + ROW_COUNT));

        //清空普通插入的数据
        var betweenContext = ContextUtils.createContext(dataSource);
        betweenContext.createSet(JavaBean.class)
                .delete(p -> p.getIntNumber() >= KEY_BASE && p.getIntNumber() < KEY_BASE + ROW_COUNT * 2,
                        JavaBean.class);

        //批量插入:登记后一次saveChanges
        List<JavaBean> batchBeans = buildBeans(ROW_COUNT);
        var batchContext = ContextUtils.createContext(dataSource);
        long batchStart = System.nanoTime();
        batchContext.createSet(JavaBean.class).insertRange(batchBeans);
        batchContext.saveChanges();
        long batchElapsed = (System.nanoTime() - batchStart) / 1_000_000;

        assertEquals(ROW_COUNT, batchContext.createSet(JavaBean.class)
                .count(p -> p.getIntNumber() >= KEY_BASE && p.getIntNumber() < KEY_BASE + ROW_COUNT));

        System.out.println(dataSource + ": 普通插入" + ROW_COUNT + "行 " + normalElapsed + "ms, 批量插入 " +
                batchElapsed + "ms, 提速 " + (normalElapsed * 1.0 / Math.max(1, batchElapsed)) + "x");

        //批量插入不得慢于普通插入(Sqlite的批量收益最小 留出波动余量)
        if (dataSource == EDataSource.Sqlite)
            assertTrue(batchElapsed < normalElapsed * 1.5, "批量插入耗时" + batchElapsed + "ms,普通插入" +
                    normalElapsed + "ms");
        else
            assertTrue(batchElapsed < normalElapsed, "批量插入耗时" + batchElapsed + "ms,普通插入" +
                    normalElapsed + "ms");
    }

    /**
     * 构造测试对象
     *
     * @param count 数量
     * @return 测试对象集合
     */
    private static List<JavaBean> buildBeans(int count) {
        List<JavaBean> beans = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            JavaBean bean = new JavaBean();
            bean.setIntNumber(KEY_BASE + i);
            bean.setLongNumber(i);
            bean.setByteNumber((byte) (i % 100));
            bean.setCharNumber('A');
            bean.setFloatNumber(i);
            bean.setDoubleNumber(i);
            bean.setDecimalNumber(BigDecimal.valueOf(i));
            bean.setDateTime(LocalDateTime.of(2026, 1, 1, 0, 0));
            bean.setTime(LocalTime.of(0, 0));
            bean.setDate(LocalDate.of(2026, 1, 1));
            bean.setString("批量插入-" + i);
            bean.setBool(i % 2 == 0);
            bean.setStrings(new String[]{"a", "b"});
            bean.setNumbers(Arrays.asList((long) i));
            beans.add(bean);
        }
        return beans;
    }
}
