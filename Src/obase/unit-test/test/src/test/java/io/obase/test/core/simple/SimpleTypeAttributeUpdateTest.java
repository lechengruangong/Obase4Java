package io.obase.test.core.simple;

import io.obase.providers.sql.EDataSource;
import io.obase.test.ConfigSetUp;
import io.obase.test.ContextUtils;
import io.obase.test.configuration.TestCaseSourceConfigurationManager;
import io.obase.test.domain.simpleType.JavaBean;
import io.obase.test.domain.simpleType.NullableJavaBean;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ArgumentsSource;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * JavaBean 与 NullableJavaBean 的属性即时更新的集成测试
 * 覆盖在真实数据源上按属性名对属性做增量更新与设值更新
 */
@ExtendWith(ConfigSetUp.class)
public class SimpleTypeAttributeUpdateTest {

    /**
     * 测试用的主键值
     */
    private static final int KEY = 1;

    /**
     * 每个测试方法执行前重建数据
     */
    @BeforeEach
    public void beforeEach() {
        for (var dataSource : TestCaseSourceConfigurationManager.getDataSources()) {
            var context = ContextUtils.createContext(dataSource);
            //销毁可能存在的旧对象
            context.createSet(JavaBean.class).delete(p -> p.getIntNumber() == KEY, JavaBean.class);
            context.createSet(NullableJavaBean.class).delete(p -> p.getIntNumber() == KEY, NullableJavaBean.class);

            //添加新对象
            JavaBean javaBean = new JavaBean();
            javaBean.setIntNumber(KEY);
            javaBean.setLongNumber(100L);
            javaBean.setDoubleNumber(1.5D);
            javaBean.setDecimalNumber(BigDecimal.valueOf(1.5D));
            javaBean.setFieldMappingNumber(10);
            javaBean.setString("初始字符串");
            javaBean.setBool(false);
            javaBean.setStrings(new String[]{"A"});
            javaBean.setNumbers(List.of(1L));
            javaBean.setNullableNumbers(List.of(1L));
            javaBean.setDateTime(LocalDateTime.now());
            javaBean.setDate(LocalDate.now());
            javaBean.setTime(LocalTime.now());
            javaBean.setUuid(UUID.randomUUID());
            javaBean.setCharNumber('j');
            javaBean.setFloatNumber(1.5F);
            javaBean.setByteNumber((byte) 1);
            javaBean.setShortNumber((short) 1);
            context.createSet(JavaBean.class).attach(javaBean);

            NullableJavaBean nullableJavaBean = new NullableJavaBean();
            nullableJavaBean.setIntNumber(KEY);
            nullableJavaBean.setLongNumber(7L);
            nullableJavaBean.setDoubleNumber(1.5D);
            nullableJavaBean.setDecimalNumber(BigDecimal.valueOf(1.5D));
            context.createSet(NullableJavaBean.class).attach(nullableJavaBean);

            context.saveChanges();
        }
    }

    /**
     * 每个测试方法执行后清理数据
     */
    @AfterEach
    public void afterEach() {
        for (var dataSource : TestCaseSourceConfigurationManager.getDataSources()) {
            var context = ContextUtils.createContext(dataSource);
            context.createSet(JavaBean.class).delete(p -> p.getIntNumber() == KEY, JavaBean.class);
            context.createSet(NullableJavaBean.class).delete(p -> p.getIntNumber() == KEY, NullableJavaBean.class);
        }
    }

    /**
     * 测试为属性设置原值加上增量值
     * 同时覆盖属性名为映射字段名的情形 以及不存在的属性名
     *
     * @param dataSource 数据源
     */
    @ParameterizedTest
    @ArgumentsSource(TestCaseSourceConfigurationManager.class)
    public void increaseAttributesTest(EDataSource dataSource) {
        var context = ContextUtils.createContext(dataSource);

        //多个属性同时增量 键为属性名称
        Map<String, Object> increaseValues = new LinkedHashMap<>();
        increaseValues.put("longNumber", 5L);
        increaseValues.put("doubleNumber", 0.5D);
        int affected = context.createSet(JavaBean.class)
                .increaseAttributes(increaseValues, p -> p.getIntNumber() == KEY, JavaBean.class);
        assertEquals(1, affected);

        //键也可以是映射字段名
        Map<String, Object> fieldIncreaseValues = new LinkedHashMap<>();
        fieldIncreaseValues.put("field_mapping_number", 5);
        int fieldAffected = context.createSet(JavaBean.class)
                .increaseAttributes(fieldIncreaseValues, p -> p.getIntNumber() == KEY, JavaBean.class);
        assertEquals(1, fieldAffected);

        //可空值类型的属性同样支持增量
        Map<String, Object> nullableIncreaseValues = new LinkedHashMap<>();
        nullableIncreaseValues.put("longNumber", 3L);
        int nullableAffected = context.createSet(NullableJavaBean.class)
                .increaseAttributes(nullableIncreaseValues, p -> p.getIntNumber() == KEY, NullableJavaBean.class);
        assertEquals(1, nullableAffected);

        //不存在的属性名 应抛出参数异常
        Map<String, Object> unknownValues = new LinkedHashMap<>();
        unknownValues.put("noSuchProperty", 1);
        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
                () -> context.createSet(JavaBean.class)
                        .increaseAttributes(unknownValues, p -> p.getIntNumber() == KEY, JavaBean.class));
        assertTrue(exception.getMessage().contains("无法与"));

        //从新的上下文读取 确认已写入数据库
        var readContext = ContextUtils.createContext(dataSource);
        JavaBean javaBean = readContext.createSet(JavaBean.class)
                .filter(p -> p.getIntNumber() == KEY).toList().stream().findFirst().orElse(null);
        assertNotNull(javaBean);
        assertEquals(105L, javaBean.getLongNumber());
        assertEquals(2D, javaBean.getDoubleNumber(), 0.0001D);
        assertEquals(15, javaBean.getFieldMappingNumber());

        NullableJavaBean nullableJavaBean = readContext.createSet(NullableJavaBean.class)
                .filter(p -> p.getIntNumber() == KEY).toList().stream().findFirst().orElse(null);
        assertNotNull(nullableJavaBean);
        assertEquals(10L, nullableJavaBean.getLongNumber());
    }

    /**
     * 测试为属性设置新值
     * 同时覆盖属性名为映射字段名的情形 以及不存在的属性名
     *
     * @param dataSource 数据源
     */
    @ParameterizedTest
    @ArgumentsSource(TestCaseSourceConfigurationManager.class)
    public void setAttributesTest(EDataSource dataSource) {
        var context = ContextUtils.createContext(dataSource);

        //多个属性同时设值 键为属性名称
        Map<String, Object> newValues = new LinkedHashMap<>();
        newValues.put("string", "更新后的字符串");
        newValues.put("bool", true);
        int affected = context.createSet(JavaBean.class)
                .setAttributes(newValues, p -> p.getIntNumber() == KEY, JavaBean.class);
        assertEquals(1, affected);

        //键也可以是映射字段名
        Map<String, Object> fieldNewValues = new LinkedHashMap<>();
        fieldNewValues.put("field_mapping_number", 100);
        int fieldAffected = context.createSet(JavaBean.class)
                .setAttributes(fieldNewValues, p -> p.getIntNumber() == KEY, JavaBean.class);
        assertEquals(1, fieldAffected);

        //可空值类型的属性同样支持设值
        Map<String, Object> nullableNewValues = new LinkedHashMap<>();
        nullableNewValues.put("longNumber", 42L);
        int nullableAffected = context.createSet(NullableJavaBean.class)
                .setAttributes(nullableNewValues, p -> p.getIntNumber() == KEY, NullableJavaBean.class);
        assertEquals(1, nullableAffected);

        //不存在的属性名 应抛出参数异常
        Map<String, Object> unknownValues = new LinkedHashMap<>();
        unknownValues.put("noSuchProperty", 1);
        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
                () -> context.createSet(JavaBean.class)
                        .setAttributes(unknownValues, p -> p.getIntNumber() == KEY, JavaBean.class));
        assertTrue(exception.getMessage().contains("无法与"));

        //从新的上下文读取 确认已写入数据库
        var readContext = ContextUtils.createContext(dataSource);
        JavaBean javaBean = readContext.createSet(JavaBean.class)
                .filter(p -> p.getIntNumber() == KEY).toList().stream().findFirst().orElse(null);
        assertNotNull(javaBean);
        assertEquals("更新后的字符串", javaBean.getString());
        assertTrue(javaBean.getBool());
        assertEquals(100, javaBean.getFieldMappingNumber());

        NullableJavaBean nullableJavaBean = readContext.createSet(NullableJavaBean.class)
                .filter(p -> p.getIntNumber() == KEY).toList().stream().findFirst().orElse(null);
        assertNotNull(nullableJavaBean);
        assertEquals(42L, nullableJavaBean.getLongNumber());
    }
}
