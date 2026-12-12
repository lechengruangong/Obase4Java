package io.obase.test.core.functional;

import io.obase.providers.sql.EDataSource;
import io.obase.test.ConfigSetUp;
import io.obase.test.ContextUtils;
import io.obase.test.configuration.TestCaseSourceConfigurationManager;
import io.obase.test.domain.functional.ContactDetail;
import io.obase.test.domain.functional.ContactPerson;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ArgumentsSource;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 复杂属性为空时保存的回归测试
 * 复杂属性值为空时 保存不应抛出空指针异常 对应的子字段应写入空值
 */
@ExtendWith(ConfigSetUp.class)
public class ComplexAttributeNullTest {

    /**
     * 清理冗余数据
     */
    @BeforeAll
    public static void beforeAll() {
        for (var dataSource : TestCaseSourceConfigurationManager.getDataSources()) {
            var context = ContextUtils.createContext(dataSource);
            context.createSet(ContactPerson.class).delete(p -> p.getId() > 0, ContactPerson.class);
        }
    }

    /**
     * 清理数据
     */
    @AfterAll
    public static void afterAll() {
        for (var dataSource : TestCaseSourceConfigurationManager.getDataSources()) {
            var context = ContextUtils.createContext(dataSource);
            context.createSet(ContactPerson.class).delete(p -> p.getId() > 0, ContactPerson.class);
        }
    }

    /**
     * 复杂属性为空时保存 不抛异常 子字段写入空值
     */
    @ParameterizedTest
    @ArgumentsSource(TestCaseSourceConfigurationManager.class)
    public void saveComplexAttributeNullWritesNullTest(EDataSource dataSource) {
        var context = ContextUtils.createContext(dataSource);

        ContactPerson person = new ContactPerson();
        person.setName("空复杂属性");
        person.setContact(null);
        context.attach(person);
        //复杂属性为空时 保存不应抛出异常
        context.saveChanges();

        assertTrue(person.getId() > 0);

        int personId = person.getId();
        var saved = context.createSet(ContactPerson.class).findFirst(p -> p.getId() == personId).orElse(null);
        assertNotNull(saved);
        assertEquals("空复杂属性", saved.getName());
        //所有子字段均为空
        assertTrue(saved.getContact() == null || (saved.getContact().getStreet() == null &&
                saved.getContact().getCity() == null && saved.getContact().getPostcode() == null));
    }

    /**
     * 复杂属性不为空时仍按原逻辑写入各子字段
     */
    @ParameterizedTest
    @ArgumentsSource(TestCaseSourceConfigurationManager.class)
    public void saveComplexAttributeNotNullWritesValuesTest(EDataSource dataSource) {
        var context = ContextUtils.createContext(dataSource);

        ContactDetail detail = new ContactDetail();
        detail.setStreet("某某街");
        detail.setCity("某某市");
        detail.setPostcode("430000");

        ContactPerson person = new ContactPerson();
        person.setName("含复杂属性");
        person.setContact(detail);
        context.attach(person);
        context.saveChanges();

        assertTrue(person.getId() > 0);

        int personId = person.getId();
        var saved = context.createSet(ContactPerson.class).findFirst(p -> p.getId() == personId).orElse(null);
        assertNotNull(saved);
        assertNotNull(saved.getContact());
        assertEquals("某某街", saved.getContact().getStreet());
        assertEquals("某某市", saved.getContact().getCity());
        assertEquals("430000", saved.getContact().getPostcode());
    }
}
