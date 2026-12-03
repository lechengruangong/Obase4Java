package io.obase.test.core.functional;

import io.obase.providers.sql.EDataSource;
import io.obase.test.ConfigSetUp;
import io.obase.test.ContextUtils;
import io.obase.test.configuration.TestCaseSourceConfigurationManager;
import io.obase.test.domain.association.Class;
import io.obase.test.domain.functional.dataError.DataErrorStudent;
import io.obase.test.domain.functional.dataError.DataErrorStudentInfo;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ArgumentsSource;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 数据错误(关联引用是一对一 但数据是一对多)的关联测试
 */
@ExtendWith(ConfigSetUp.class)
public class DataErrorTest {

    /**
     * 不存在的学校标识 用于构造外键指向不存在数据的数据错误场景
     */
    private static final long NOT_EXIST_SCHOOL_ID = 999999L;

    /**
     * 初始化方法
     */
    @BeforeAll
    public static void beforeAll() {

        for (var dataSource : TestCaseSourceConfigurationManager.getDataSources()) {
            var context = ContextUtils.createContext(dataSource);

            //清理可能的冗余数据
            context.createSet(DataErrorStudent.class).delete(p -> p.getStudentId() >= 0, DataErrorStudent.class);
            context.createSet(DataErrorStudentInfo.class).delete(p -> p.getStudentInfoId() >= 0, DataErrorStudentInfo.class);
            context.createSet(Class.class).delete(p -> p.getSchoolId() == NOT_EXIST_SCHOOL_ID, Class.class);

            context = ContextUtils.createContext(dataSource);

            //加入测试数据
            DataErrorStudent stu = new DataErrorStudent();
            stu.setStudentId(1);
            stu.setName("小1");


            for (int i = 1; i < 3; i++) {
                context.attach(stu);
                DataErrorStudentInfo studentInfo = new DataErrorStudentInfo();
                studentInfo.setBackground("普通" + i);
                studentInfo.setDescription("普普通通" + i);
                studentInfo.setStudentId(1);
                studentInfo.setStudentInfoId(i);
                context.attach(studentInfo);
            }

            //添加一个班级 其学校标识在数据库中不存在 用于测试包含不存在的关联引用时的查询
            Class errorClass = new Class();
            errorClass.setName("数据错误的班级");
            errorClass.setSchoolId(NOT_EXIST_SCHOOL_ID);
            context.attach(errorClass);

            context.saveChanges();
        }
    }

    /**
     * 销毁方法
     */
    @AfterAll
    public static void afterAll() {

        for (var dataSource : TestCaseSourceConfigurationManager.getDataSources()) {
            var context = ContextUtils.createContext(dataSource);

            //清理可能的冗余数据
            context.createSet(DataErrorStudent.class).delete(p -> p.getStudentId() >= 0, DataErrorStudent.class);
            context.createSet(DataErrorStudentInfo.class).delete(p -> p.getStudentInfoId() >= 0, DataErrorStudentInfo.class);
            context.createSet(Class.class).delete(p -> p.getSchoolId() == NOT_EXIST_SCHOOL_ID, Class.class);
        }
    }

    /**
     * 测试错误数据
     * 关联引用是一对一 但数据是一对多
     *
     * @param dataSource 数据源
     */
    @ParameterizedTest
    @ArgumentsSource(TestCaseSourceConfigurationManager.class)
    public void test(EDataSource dataSource) {
        var context = ContextUtils.createContext(dataSource);
        //加载一对一关联
        DataErrorStudent student = context.createSet(DataErrorStudent.class).include(DataErrorStudent::getStudentInfo).findFirst().orElse(null);
        //此时军不为空
        assertNotNull(student);
        assertNotNull(student.getStudentInfo());
        //随意修改一个属性
        student.setName("小X");
        //保存后
        context.saveChanges();

        //此时 DataErrorStudentInfo中StudentId为1的 仍然有多个 没有被关联解除
        var count = context.createSet(DataErrorStudentInfo.class).count(p -> p.getStudentId() == 1);
        //仍然有两个
        assertEquals(2, count);
        //使用无法转换的字符串进行查询
        var exception1 = assertThrows(RuntimeException.class, () -> {
            var newContext = ContextUtils.createContext(dataSource);
            //查询学生
            newContext.createSet(DataErrorStudent.class).include(DataErrorStudent::getStudentInfo).findFirst(p -> p.getStudentId() == Long.parseLong("aaa"));
        }, "应抛出异常:无法构造表达式解析器,请参考内部异常.");
        assertNotNull(exception1);
        assertTrue(exception1.getMessage().contains("无法构造表达式解析器,请参考内部异常."));

        //新建一个关联 但是不附加新对象
        var saveContext = ContextUtils.createContext(dataSource);

        //加入一个DataErrorStudent
        DataErrorStudent stu = new DataErrorStudent();
        stu.setStudentId(4);
        stu.setName("小4");
        //附加
        saveContext.attach(stu);
        //加入一个DataErrorStudentInfo 但是不附加
        DataErrorStudentInfo studentInfo = new DataErrorStudentInfo();
        studentInfo.setBackground("普通4");
        studentInfo.setDescription("普普通通4");
        studentInfo.setStudentId(4);
        studentInfo.setStudentInfoId(4);
        //建立关联
        stu.setStudentInfo(studentInfo);

        //保存
        var exception2 = assertThrows(IllegalArgumentException.class, saveContext::saveChanges, "应抛出异常:发生了伴随关联保存错误:已建立了伴随关联,但参与该关联的关联端对象中存在没有附加到上下文的对象,请检查以下类型的新对象有没有正确的附加:DataErrorStudentInfo.");
        assertNotNull(exception2);
        assertTrue(exception2.getMessage().contains("发生了伴随关联保存错误:已建立了伴随关联,但参与该关联的关联端对象中存在没有附加到上下文的对象,请检查以下类型的新对象有没有正确的附加:DataErrorStudentInfo."));

        //关联引用的外键指向一个不存在的数据 查询时包含该关联引用
        var classContext = ContextUtils.createContext(dataSource);
        //查询学校标识在数据库中不存在的班级 并包含学校引用
        var errorClass = classContext.createSet(Class.class).include(Class::getSchool)
                .findFirst(p -> p.getSchoolId() == NOT_EXIST_SCHOOL_ID).orElse(null);
        //班级本身能查到
        assertNotNull(errorClass);
        assertEquals(NOT_EXIST_SCHOOL_ID, errorClass.getSchoolId());
        //学校标识在数据库中不存在 关联引用应为null 而不是抛出异常
        assertNull(errorClass.getSchool());
    }
}
