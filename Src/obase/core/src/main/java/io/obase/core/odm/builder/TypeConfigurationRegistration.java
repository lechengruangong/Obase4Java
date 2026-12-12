/*
┌──────────────────────────────────────────────────────────────┐
│　描   述：配置项登记记录,记录建模器中每一次配置项的登记.
│　作   者：Obase开发团队
│　版权所有：武汉乐程软工科技有限公司
│　创建时间：2026-12-5 17:00:00
└──────────────────────────────────────────────────────────────┘
*/
package io.obase.core.odm.builder;

/**
 * 配置项登记记录
 * 记录建模人员每调用一次配置入口（entity、complex、association(Class)或association方法）的登记，按登记顺序排列
 */
public class TypeConfigurationRegistration {

    /**
     * 配置项对应的Java类型
     */
    private final Class<?> clrType;

    /**
     * 配置入口的名称
     */
    private final String entry;

    /**
     * 登记序号
     */
    private final int sequence;

    /**
     * 初始化TypeConfigurationRegistration类的新实例
     *
     * @param clrType  配置项对应的Java类型 隐式关联块为null
     * @param entry    配置入口的名称
     * @param sequence 登记序号 从1开始
     */
    TypeConfigurationRegistration(Class<?> clrType, String entry, int sequence) {
        this.clrType = clrType;
        this.entry = entry;
        this.sequence = sequence;
    }

    /**
     * 获取配置项对应的Java类型
     * 隐式关联块是通过association方法建立的，没有对应的Java类型，此属性为null
     *
     * @return 配置项对应的Java类型
     */
    public Class<?> getClrType() {
        return this.clrType;
    }

    /**
     * 获取配置入口的名称，取值为entity、complex、association或association()
     *
     * @return 配置入口的名称
     */
    public String getEntry() {
        return this.entry;
    }

    /**
     * 获取登记序号，从1开始按登记顺序递增
     *
     * @return 登记序号
     */
    public int getSequence() {
        return this.sequence;
    }
}
