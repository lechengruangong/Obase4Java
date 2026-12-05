/*
┌──────────────────────────────────────────────────────────────┐
│　描   述：验证器的模型与配置项快照测试.
│　作   者：Obase开发团队
│　版权所有：武汉乐程软工科技有限公司
│　创建时间：2026-12-5 17:20:00
└──────────────────────────────────────────────────────────────┘
*/
package io.obase.test.core.functional;

import io.obase.core.odm.AssociationReference;
import io.obase.core.odm.AssociationType;
import io.obase.core.odm.EntityType;
import io.obase.core.odm.ObjectDataModel;
import io.obase.core.odm.OdmValidator;
import io.obase.core.odm.StructuralType;
import io.obase.core.odm.builder.EntityTypeConfiguration;
import io.obase.core.odm.builder.ModelBuilder;
import io.obase.core.odm.builder.ModelConfigurationSnapshot;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/**
 * 验证器的模型与配置项快照测试
 * 用于验证OdmValidator在验证后能够提供模型和配置项快照供审阅使用
 */
public class OdmValidatorSnapshotTest {

    /**
     * 合法模型
     * 验证通过时应提供模型和配置项快照
     */
    @Test
    public void validateValidModelExposesModelAndConfiguration() {
        OdmValidator.ValidationResult result = new ValidModelValidator().validate();

        Assertions.assertTrue(result.getIsValid());
        Assertions.assertNotNull(result.getModel());
        Assertions.assertNotNull(result.getConfiguration());
        //两个实体型配置项
        Assertions.assertEquals(2, result.getConfiguration().getTypeConfigurations().size());
        //没有隐式关联
        Assertions.assertEquals(0, result.getConfiguration().getImplicitAssociationConfigurators().size());
        //两条配置项登记记录
        Assertions.assertEquals(2, result.getConfiguration().getRegistrations().size());
        Assertions.assertTrue(result.getConfiguration().getRegistrations().stream()
                .allMatch(p -> p.getEntry().equals("Entity")));
    }

    /**
     * 非法模型
     * 验证未通过时模型为null 但配置项快照仍然可用
     */
    @Test
    public void validateInvalidModelStillExposesConfiguration() {
        OdmValidator.ValidationResult result = new InvalidModelValidator().validate();

        Assertions.assertFalse(result.getIsValid());
        Assertions.assertNull(result.getModel());
        Assertions.assertNotNull(result.getConfiguration());
        Assertions.assertEquals(1, result.getConfiguration().getTypeConfigurations().size());
        Assertions.assertEquals(1, result.getConfiguration().getRegistrations().size());
    }

    /**
     * 同一类型被重复配置
     * 配置项字典只保留一个配置项 但登记记录能反映出配置了两次
     */
    @Test
    public void validateEntityConfiguredTwiceRegistrationRecorded() {
        OdmValidator.ValidationResult result = new RepeatEntityValidator().validate();

        Assertions.assertEquals(2, result.getConfiguration().getRegistrations().stream()
                .filter(p -> p.getEntry().equals("Entity")).count());
        Assertions.assertEquals(java.util.Arrays.asList(1, 2), result.getConfiguration().getRegistrations().stream()
                .map(p -> p.getSequence()).collect(Collectors.toList()));
        //重复配置后仍然是同一个配置项
        Assertions.assertEquals(1, result.getConfiguration().getTypeConfigurations().size());
    }

    /**
     * 同一类型先用复杂类型入口 再用实体型入口配置
     * 后写的实体型配置项会覆盖先写的复杂类型配置项 登记记录能反映入口的变化
     */
    @Test
    public void validateComplexThenEntityRegistrationShowsOverwrite() {
        OdmValidator.ValidationResult result = new ComplexThenEntityValidator().validate();

        Assertions.assertEquals(2, result.getConfiguration().getRegistrations().size());
        Assertions.assertEquals("Complex", result.getConfiguration().getRegistrations().get(0).getEntry());
        Assertions.assertEquals("Entity", result.getConfiguration().getRegistrations().get(1).getEntry());
        Assertions.assertEquals(1, result.getConfiguration().getTypeConfigurations().size());
        //生效的是后写的实体型配置项
        Assertions.assertTrue(result.getConfiguration().getTypeConfigurations().values().iterator().next()
                instanceof EntityTypeConfiguration);
    }

    /**
     * 类型既被忽略又被配置
     * 忽略类型集合与配置项字典会同时包含该类型 配置项实际不会生效
     */
    @Test
    public void validateIgnoredTypeConfiguredIgnoreAndConfigurationBothVisible() {
        OdmValidator.ValidationResult result = new IgnoredAndConfiguredValidator().validate();

        Assertions.assertTrue(result.getConfiguration().getIgnoredTypes().contains(SnapshotObject.class));
        Assertions.assertTrue(result.getConfiguration().getTypeConfigurations().containsKey(SnapshotObject.class));
    }

    /**
     * 同一组关联端配置了两个隐式关联块
     * 两个建造器的关联端标签相同 建造后模型里会多出一个没有被任何引用元素使用的关联型
     */
    @Test
    public void validateImplicitAssociationConfiguredTwiceEndsTagDuplicated() {
        OdmValidator.ValidationResult result = new DuplicateImplicitAssociationValidator().validate();

        List<io.obase.core.odm.builder.implicitAssociationConfigor.AssociationConfiguratorBuilder> builders =
                result.getConfiguration().getImplicitAssociationConfigurators();
        Assertions.assertEquals(2, builders.size());
        Assertions.assertTrue(builders.stream().allMatch(p -> p.getEndCount() == 2));
        Assertions.assertEquals(builders.get(0).getEndsTag(), builders.get(1).getEndsTag());

        //模型可以正常建造 但会多出一个孤儿关联型
        Assertions.assertTrue(result.getIsValid());
        ObjectDataModel model = result.getModel();
        Assertions.assertNotNull(model);
        List<AssociationType> associationTypes = model.getTypes().stream()
                .filter(p -> p instanceof AssociationType).map(p -> (AssociationType) p).collect(Collectors.toList());
        Assertions.assertEquals(2, associationTypes.size());

        List<AssociationType> usedTypes = new ArrayList<>();
        for (StructuralType type : model.getTypes()) {
            if (!(type instanceof EntityType))
                continue;
            usedTypes.addAll(type.getElements().stream().filter(p -> p instanceof AssociationReference)
                    .map(p -> ((AssociationReference) p).getAssociationType()).collect(Collectors.toList()));
        }
        //两个关联型中 一个被两处引用元素使用 另一个是孤儿
        Assertions.assertEquals(0, usedTypes.stream().filter(p -> p == associationTypes.get(0)).count());
        Assertions.assertEquals(2, usedTypes.stream().filter(p -> p == associationTypes.get(1)).count());
    }

    /**
     * 测试用的简单对象
     */
    public static class SnapshotObject {

        /**
         * 主键
         */
        private int id;

        /**
         * 名称
         */
        private String name;

        public int getId() {
            return this.id;
        }

        public void setId(int id) {
            this.id = id;
        }

        public String getName() {
            return this.name;
        }

        public void setName(String name) {
            this.name = name;
        }
    }

    /**
     * 测试用的没有主键的对象
     */
    public static class NoKeyObject {

        /**
         * 名称
         */
        private String name;

        public String getName() {
            return this.name;
        }

        public void setName(String name) {
            this.name = name;
        }
    }

    /**
     * 测试用的客户
     */
    public static class SnapshotCustomer {

        /**
         * 主键
         */
        private int customerId;

        /**
         * 名称
         */
        private String name;

        /**
         * 订单
         */
        private List<SnapshotOrder> orders;

        public int getCustomerId() {
            return this.customerId;
        }

        public void setCustomerId(int customerId) {
            this.customerId = customerId;
        }

        public String getName() {
            return this.name;
        }

        public void setName(String name) {
            this.name = name;
        }

        public List<SnapshotOrder> getOrders() {
            return this.orders;
        }

        public void setOrders(List<SnapshotOrder> orders) {
            this.orders = orders;
        }
    }

    /**
     * 测试用的订单
     */
    public static class SnapshotOrder {

        /**
         * 主键
         */
        private int orderId;

        /**
         * 标题
         */
        private String title;

        /**
         * 客户
         */
        private SnapshotCustomer customer;

        public int getOrderId() {
            return this.orderId;
        }

        public void setOrderId(int orderId) {
            this.orderId = orderId;
        }

        public String getTitle() {
            return this.title;
        }

        public void setTitle(String title) {
            this.title = title;
        }

        public SnapshotCustomer getCustomer() {
            return this.customer;
        }

        public void setCustomer(SnapshotCustomer customer) {
            this.customer = customer;
        }
    }

    /**
     * 合法模型验证器
     */
    private static class ValidModelValidator extends OdmValidator {

        @Override
        protected void createModel(ModelBuilder modelBuilder) {
            modelBuilder.entity(SnapshotObject.class).hasKeyAttribute(SnapshotObject::getId);
            modelBuilder.entity(SnapshotCustomer.class).hasKeyAttribute(SnapshotCustomer::getCustomerId);
        }
    }

    /**
     * 非法模型验证器 实体没有主键
     */
    private static class InvalidModelValidator extends OdmValidator {

        @Override
        protected void createModel(ModelBuilder modelBuilder) {
            modelBuilder.entity(NoKeyObject.class);
        }
    }

    /**
     * 重复配置同一类型的验证器
     */
    private static class RepeatEntityValidator extends OdmValidator {

        @Override
        protected void createModel(ModelBuilder modelBuilder) {
            modelBuilder.entity(SnapshotObject.class).hasKeyAttribute(SnapshotObject::getId);
            modelBuilder.entity(SnapshotObject.class);
        }
    }

    /**
     * 先用复杂类型入口再用实体型入口配置同一类型的验证器
     */
    private static class ComplexThenEntityValidator extends OdmValidator {

        @Override
        protected void createModel(ModelBuilder modelBuilder) {
            modelBuilder.complex(SnapshotObject.class);
            modelBuilder.entity(SnapshotObject.class);
        }
    }

    /**
     * 既忽略又配置同一类型的验证器
     */
    private static class IgnoredAndConfiguredValidator extends OdmValidator {

        @Override
        protected void createModel(ModelBuilder modelBuilder) {
            modelBuilder.ignore(SnapshotObject.class);
            modelBuilder.entity(SnapshotObject.class).hasKeyAttribute(SnapshotObject::getId);
        }
    }

    /**
     * 重复配置隐式关联的验证器
     */
    private static class DuplicateImplicitAssociationValidator extends OdmValidator {

        @Override
        protected void createModel(ModelBuilder modelBuilder) {
            modelBuilder.entity(SnapshotCustomer.class).hasKeyAttribute(SnapshotCustomer::getCustomerId);
            modelBuilder.entity(SnapshotOrder.class).hasKeyAttribute(SnapshotOrder::getOrderId);

            //第一块隐式关联配置
            io.obase.core.odm.builder.implicitAssociationConfigor.AssociationConfiguratorBuilder first = modelBuilder.association();
            first.associationEnd(SnapshotCustomer.class).associationReference(SnapshotCustomer::getOrders);
            first.associationEnd(SnapshotOrder.class).associationReference(SnapshotOrder::getCustomer);

            //第二块隐式关联配置 与第一块完全相同
            io.obase.core.odm.builder.implicitAssociationConfigor.AssociationConfiguratorBuilder second = modelBuilder.association();
            second.associationEnd(SnapshotCustomer.class).associationReference(SnapshotCustomer::getOrders);
            second.associationEnd(SnapshotOrder.class).associationReference(SnapshotOrder::getCustomer);
        }
    }
}
