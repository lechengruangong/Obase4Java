/*
┌──────────────────────────────────────────────────────────────┐
│　描   述：建模器配置项快照,用于在验证模型后审阅配置是否存在重复或覆盖.
│　作   者：Obase开发团队
│　版权所有：武汉乐程软工科技有限公司
│　创建时间：2026-12-5 17:00:00
└──────────────────────────────────────────────────────────────┘
*/
package io.obase.core.odm.builder;

import io.obase.core.odm.builder.implicitAssociationConfigor.AssociationConfiguratorBuilder;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 建模器配置项快照
 * 用于在验证模型后审阅配置项是否存在重复、互相覆盖或被忽略的情况
 * 快照在建造模型之前生成，因此即使完整性检查未通过也能审阅配置
 */
public class ModelConfigurationSnapshot {

    /**
     * 类型配置项字典的副本
     */
    private final Map<Class<?>, StructuralTypeConfiguration<?>> typeConfigurations;

    /**
     * 隐式关联型配置器的建造器集合
     */
    private final List<AssociationConfiguratorBuilder> implicitAssociationConfigurators;

    /**
     * 被忽略的类型集合
     */
    private final Set<Class<?>> ignoredTypes;

    /**
     * 配置项登记记录
     */
    private final List<TypeConfigurationRegistration> registrations;

    /**
     * 初始化ModelConfigurationSnapshot类的新实例
     *
     * @param typeConfigurations               类型配置项字典的副本
     * @param implicitAssociationConfigurators 隐式关联型配置器的建造器集合
     * @param ignoredTypes                     被忽略的类型集合
     * @param registrations                    配置项登记记录
     */
    ModelConfigurationSnapshot(Map<Class<?>, StructuralTypeConfiguration<?>> typeConfigurations,
                               List<AssociationConfiguratorBuilder> implicitAssociationConfigurators,
                               Set<Class<?>> ignoredTypes,
                               List<TypeConfigurationRegistration> registrations) {
        this.typeConfigurations = typeConfigurations;
        this.implicitAssociationConfigurators = implicitAssociationConfigurators;
        this.ignoredTypes = ignoredTypes;
        this.registrations = registrations;
    }

    /**
     * 获取类型配置项字典，键为Java类型，值为该类型的配置项
     * 同一类型被多次配置时，此处只会保留最后一次生效的配置项
     *
     * @return 类型配置项字典
     */
    public Map<Class<?>, StructuralTypeConfiguration<?>> getTypeConfigurations() {
        return this.typeConfigurations;
    }

    /**
     * 获取隐式关联型配置器的建造器集合，每调用一次建模器的association方法就会新增一个元素
     * 同一组关联端类型会生成相同的关联端标签，据此可判断是否存在重复的隐式关联配置
     *
     * @return 隐式关联型配置器的建造器集合
     */
    public List<AssociationConfiguratorBuilder> getImplicitAssociationConfigurators() {
        return this.implicitAssociationConfigurators;
    }

    /**
     * 获取被忽略的类型集合
     *
     * @return 被忽略的类型集合
     */
    public Set<Class<?>> getIgnoredTypes() {
        return this.ignoredTypes;
    }

    /**
     * 获取配置项登记记录，按登记顺序排列
     * 用于判断同一类型是否被重复配置，或被后写的配置覆盖
     *
     * @return 配置项登记记录
     */
    public List<TypeConfigurationRegistration> getRegistrations() {
        return this.registrations;
    }
}
