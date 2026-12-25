package io.obase.test.core.functional;

import io.obase.providers.sql.EDataSource;
import io.obase.providers.sql.SqlParameterizedView;
import io.obase.providers.sql.sqlobject.ChangeSql;
import io.obase.providers.sql.sqlobject.QuerySql;
import io.obase.test.ConfigSetUp;
import io.obase.test.ContextUtils;
import io.obase.test.configuration.TestCaseSourceConfigurationManager;
import io.obase.test.domain.simpleType.JavaBean;
import io.obase.test.infrastructure.configuration.RelationshipDataBaseConfigurationManager;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ArgumentsSource;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * QuerySqlParameterView查看执行的SQL语句测试
 */
@ExtendWith(ConfigSetUp.class)
public class SqlParameterViewTest {

    /**
     * 初始化方法
     */
    @BeforeAll
    public static void beforeAll() {

        for (var dataSource : TestCaseSourceConfigurationManager.getDataSources()) {
            var context = ContextUtils.createContext(dataSource);

            //清理可能的冗余数据
            context.createSet(JavaBean.class).delete(p -> p.getIntNumber() >= 0, JavaBean.class);

            for (int i = 1; i < 21; i++) {
                var javaBean = new JavaBean();
                javaBean.setIntNumber(i);
                javaBean.setBool(i % 2 == 0);
                javaBean.setDecimalNumber(BigDecimal.valueOf(Math.pow(Math.PI, i)));
                javaBean.setString(i + "号字符串");
                String[] strings = new String[3];
                strings[0] = String.valueOf(i - 1);
                strings[1] = String.valueOf(i);
                strings[2] = String.valueOf(i + 1);
                javaBean.setStrings(strings);
                javaBean.setDateTime(LocalDateTime.now());
                javaBean.setLongNumber(i);
                javaBean.setByteNumber((byte) i);
                javaBean.setCharNumber('\u006A');
                javaBean.setFloatNumber((float) Math.pow(Math.PI, i));
                javaBean.setDoubleNumber(Math.pow(Math.PI, i));
                javaBean.setDate(LocalDate.now());
                javaBean.setTime(LocalTime.now());
                javaBean.setUuid(UUID.randomUUID());

                context.createSet(JavaBean.class).attach(javaBean);
            }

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
            context.createSet(JavaBean.class).delete(p -> p.getIntNumber() >= 0, JavaBean.class);
        }
    }

    /**
     * 测试方法
     */
    @ParameterizedTest
    @ArgumentsSource(TestCaseSourceConfigurationManager.class)
    public void test(EDataSource dataSource) {
        var context = ContextUtils.createContext(dataSource);

        //注册一个映射模块
        context.registerModule((savingPipeline, deletingPipeline, queryPipeline, directlyChangingPipeline, objectContext) -> {
            //查询sql执行前
            queryPipeline.getIQueryPipelinePreExecuteCommand().addListener(eventObject -> {
                var obj = eventObject.getContext().getCommand();
                assertNotNull(obj);
                var view = SqlParameterizedView.getSqlParameterizedView((QuerySql) obj, dataSource);
                assertNotNull(view);
                assertNotNull(view.getSimpleSqlString());
            });
            //保存(Update/Insert)Sql执行前
            savingPipeline.getSavingPreExecuteCommand().addListener(eventObject -> {
                var obj = eventObject.getCommand();
                assertNotNull(obj);
                var view = SqlParameterizedView.getSqlParameterizedView((ChangeSql) obj, dataSource);
                assertNotNull(view);
                assertNotNull(view.getSimpleSqlString());
            });
            //标记删除Sql执行前
            deletingPipeline.getDeletingPreExecuteCommand().addListener(eventObject -> {
                var obj = eventObject.getCommand();
                assertNotNull(obj);
                var view = SqlParameterizedView.getSqlParameterizedView((ChangeSql) obj, dataSource);
                assertNotNull(view);
                assertNotNull(view.getSimpleSqlString());
            });
            //直接修改Sql执行前
            directlyChangingPipeline.getDirectlyChangingPreExecuteCommand().addListener(eventObject -> {
                var obj = eventObject.getCommand();
                assertNotNull(obj);
                var view = SqlParameterizedView.getSqlParameterizedView((ChangeSql) obj, dataSource);
                assertNotNull(view);
                assertNotNull(view.getSimpleSqlString());
            });

        });

        //查看查询管道SQL
        var date = LocalDateTime.now().plusMinutes(1);
        //测试时间条件
        var list = context.createSet(JavaBean.class)
                .filter(p -> p.getDateTime().isAfter(date)).toList();

        //有0个
        assertEquals(0, list.size());

        double local = 987D;

        //复杂条件
        list = context.createSet(JavaBean.class)
                .filter(p -> p.getIntNumber() > 10 && p.getDoubleNumber() > local).toList();

        //有10个
        assertEquals(10, list.size());

        //几种布尔值的查询
        list = context.createSet(JavaBean.class).filter(p -> !p.getBool()).toList();

        assertEquals(10, list.size());

        list = context.createSet(JavaBean.class)
                .filter(p -> !"".equals(p.getString())).toList();

        //有20个
        assertEquals(20, list.size());

        String empty = "";

        list = context.createSet(JavaBean.class)
                .filter(p -> !p.getString().equals(empty)).toList();

        //有20个
        assertEquals(20, list.size());

        //查看修改管道Sql
        var bean = context.createSet(JavaBean.class).findFirst(p -> p.getIntNumber() == 1).orElse(null);
        assertNotNull(bean);
        bean.setString("123");
        context.saveChanges();

        //删除管道Sql
        context.remove(bean);
        context.saveChanges();

        //就地删除管道Sql
        context.createSet(JavaBean.class).delete(p -> true, JavaBean.class);
    }
    /**
     * 测试getSimpleSqlString按数据源将参数替换为可以直接执行的SQL字面量
     */
    @ParameterizedTest
    @ArgumentsSource(TestCaseSourceConfigurationManager.class)
    public void simpleViewStringTest(EDataSource dataSource) {
        final int marker = 101;
        final String specialText = "测试\\ 路径? @constantValue\n第二行";
        var context = ContextUtils.createContext(dataSource);
        List<SqlParameterizedView> views = new ArrayList<>();
        context.registerModule((savingPipeline, deletingPipeline, queryPipeline, directlyChangingPipeline, objectContext) -> {
            savingPipeline.getSavingPreExecuteCommand().addListener(eventObject -> {
                if (eventObject.getCommand() instanceof ChangeSql)
                    views.add(SqlParameterizedView.getSqlParameterizedView((ChangeSql) eventObject.getCommand(), dataSource));
            });
            queryPipeline.getIQueryPipelinePreExecuteCommand().addListener(eventObject -> {
                var command = eventObject.getContext().getCommand();
                if (command instanceof QuerySql)
                    views.add(SqlParameterizedView.getSqlParameterizedView((QuerySql) command, dataSource));
            });
        });
        try {
            context.createSet(JavaBean.class).delete(p -> p.getIntNumber() == marker, JavaBean.class);
            views.clear();
            JavaBean bean = new JavaBean();
            bean.setIntNumber(marker);
            bean.setLongNumber(marker);
            bean.setByteNumber((byte) 9);
            bean.setCharNumber('j');
            bean.setFloatNumber(1.25f);
            bean.setDoubleNumber(2.5d);
            bean.setDecimalNumber(new BigDecimal("123.45"));
            bean.setDateTime(LocalDateTime.of(2024, 12, 31, 23, 59, 58, 765_000_000));
            bean.setTime(LocalTime.of(8, 40, 0));
            bean.setDate(LocalDate.of(2024, 12, 31));
            bean.setString(specialText);
            bean.setBool(true);
            bean.setUuid(UUID.randomUUID());
            bean.setStrings(new String[]{"a'b", "c\\d", "e?f"});
            context.createSet(JavaBean.class).attach(bean);
            context.saveChanges();

            //保存管道产生的参数化视图：布尔值应按数据源变成1或TRUE/1
            var insertView = views.stream()
                    .filter(p -> p.getSqlString().trim().toUpperCase().startsWith("INSERT"))
                    .findFirst().orElse(null);
            assertNotNull(insertView);
            String insertSimple = insertView.getSimpleSqlString();
            assertFalse(insertSimple.contains("true"));
            assertFalse(insertSimple.contains("false"));
            if (dataSource == EDataSource.PostgreSql)
                assertTrue(insertSimple.contains("TRUE"));
            else
                assertTrue(insertSimple.contains("'1'"));

            views.clear();
            var lowerDateTime = LocalDateTime.of(2000, 1, 1, 0, 0);
            var lowerDecimal = new BigDecimal("0");
            var rows = context.createSet(JavaBean.class)
                    .filter(p -> p.getIntNumber() == marker && p.getString().equals(specialText) && p.getBool() &&
                            p.getDecimalNumber().compareTo(lowerDecimal) > 0 &&
                            p.getDateTime().isAfter(lowerDateTime))
                    .toList();
            assertEquals(1, rows.size());

            var queryView = findLastSelectView(views);
            assertNotNull(queryView);
            String simpleSql = queryView.getSimpleSqlString();
            if (dataSource == EDataSource.SqlServer)
                assertTrue(simpleSql.contains("N'"));
            else if (dataSource == EDataSource.MySql) {
                assertTrue(simpleSql.contains("\\\\"));
                assertTrue(simpleSql.contains("\\n"));
            }

            //生成的SQL可以直接在对应数据源上执行并得到与参数化查询一致的结果
            assertEquals(1, countRows(dataSource, simpleSql));

            //字符串中的单引号应双写转义，生成的SQL同样可以直接执行
            views.clear();
            final String quotedText = "O'Brien";
            var quotedRows = context.createSet(JavaBean.class).filter(p -> p.getString().equals(quotedText)).toList();
            assertEquals(0, quotedRows.size());
            queryView = findLastSelectView(views);
            assertNotNull(queryView);
            String quotedSql = queryView.getSimpleSqlString();
            assertTrue(quotedSql.contains("O''Brien"));
            assertFalse(quotedSql.contains("O'Brien"));
            assertEquals(0, countRows(dataSource, quotedSql));
        } finally {
            context.createSet(JavaBean.class).delete(p -> p.getIntNumber() == marker, JavaBean.class);
        }
    }

    /**
     * 查找最后一个带参数的查询视图
     */
    private static SqlParameterizedView findLastSelectView(List<SqlParameterizedView> views) {
        for (int index = views.size() - 1; index >= 0; index--) {
            var view = views.get(index);
            if (view.getSqlString().trim().toUpperCase().startsWith("SELECT") && !view.getParameters().isEmpty())
                return view;
        }
        return null;
    }

    /**
     * 直接执行SQL并返回结果行数
     */
    private static int countRows(EDataSource dataSource, String sql) {
        try (Connection connection = getConnection(dataSource);
             Statement statement = connection.createStatement();
             ResultSet reader = statement.executeQuery(sql)) {
            int count = 0;
            while (reader.next()) count++;
            return count;
        } catch (SQLException e) {
            throw new RuntimeException("直接执行SQL失败:" + sql, e);
        }
    }

    /**
     * 根据数据源获取连接
     */
    private static Connection getConnection(EDataSource dataSource) {
        String url = "";
        String username = "";
        String password = "";
        switch (dataSource) {
            case SqlServer -> {
                url = RelationshipDataBaseConfigurationManager.getSqlServerConnectionString();
                username = RelationshipDataBaseConfigurationManager.getSqlServerUserName();
                password = RelationshipDataBaseConfigurationManager.getSqlServerPassWord();
            }
            case MySql -> {
                url = RelationshipDataBaseConfigurationManager.getMySqlConnectionString();
                username = RelationshipDataBaseConfigurationManager.getMySqlUserName();
                password = RelationshipDataBaseConfigurationManager.getMySqlPassWord();
            }
            case Sqlite -> url = RelationshipDataBaseConfigurationManager.getSqliteConnectionString();
            case PostgreSql -> {
                url = RelationshipDataBaseConfigurationManager.getPostgreSqlConnectionString();
                username = RelationshipDataBaseConfigurationManager.getPostgreSqlUserName();
                password = RelationshipDataBaseConfigurationManager.getPostgreSqlPassWord();
            }
            default -> throw new IllegalArgumentException("暂无" + dataSource + "对应的数据库连接字符串.");
        }
        try {
            return DriverManager.getConnection(url, username, password);
        } catch (SQLException e) {
            throw new RuntimeException("创建连接失败.", e);
        }
    }

}
