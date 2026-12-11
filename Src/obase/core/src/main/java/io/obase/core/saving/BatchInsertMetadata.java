package io.obase.core.saving;

import io.obase.core.odm.AssociationEnd;
import io.obase.core.odm.AssociationEndMapping;
import io.obase.core.odm.AssociationType;
import io.obase.core.odm.Attribute;
import io.obase.core.odm.ComplexAttribute;
import io.obase.core.odm.EntityType;
import io.obase.core.odm.ObjectType;
import io.obase.core.odm.TypeElement;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * 批量插入的元数据:目标表 列集合与自增键信息
 * 列集合与单条插入路径(ObjectMapper/AttributeMapper)的规则保持一致
 */
public class BatchInsertMetadata {

    /**
     * 目标表名
     */
    private final String targetTable;

    /**
     * 参与插入的列集合(顺序即SQL中的列顺序)
     */
    private final List<BatchInsertColumn> columns;

    /**
     * 是否存在自增主键
     */
    private final boolean hasSelfIncreasedKey;

    /**
     * 自增主键的目标字段名
     */
    private final String keyTargetField;

    /**
     * 自增主键的类型
     */
    private final Class<?> keyType;

    /**
     * 自增主键在列集合中的下标
     */
    private final int keyIndex;

    /**
     * 创建批量插入元数据实例
     *
     * @param targetTable        目标表名
     * @param columns            列集合
     * @param hasSelfIncreasedKey 是否存在自增主键
     * @param keyTargetField     自增主键的目标字段名
     * @param keyType            自增主键的类型
     * @param keyIndex           自增主键在列集合中的下标
     */
    private BatchInsertMetadata(String targetTable, List<BatchInsertColumn> columns, boolean hasSelfIncreasedKey,
                                String keyTargetField, Class<?> keyType, int keyIndex) {
        this.targetTable = targetTable;
        this.columns = columns;
        this.hasSelfIncreasedKey = hasSelfIncreasedKey;
        this.keyTargetField = keyTargetField;
        this.keyType = keyType;
        this.keyIndex = keyIndex;
    }

    /**
     * 为指定的对象类型创建批量插入元数据
     *
     * @param objectType 对象类型
     * @return 批量插入元数据
     */
    public static BatchInsertMetadata create(ObjectType objectType) {
        if (objectType == null) throw new IllegalArgumentException("objectType不能为空");

        List<BatchInsertColumn> columns = new ArrayList<>();
        String keyTargetField = null;
        Class<?> keyType = null;
        int keyIndex = -1;
        boolean hasSelfIncreasedKey = false;

        //排序键与ObjectMapper一致:按元素类型排序
        List<TypeElement> elements = new ArrayList<>(objectType.getElements());
        elements.sort(Comparator.comparingInt(p -> p.getElementType().ordinal()));

        for (TypeElement element : elements) {
            if (element instanceof Attribute) {
                Attribute attr = (Attribute) element;
                //与AttributeMapper.select一致:库自动生成的值不参与
                if (attr.getDbGenerateValue()) continue;
                //与AttributeMapper.map一致:外键保证机制定义的属性不参与
                if (attr.getIsForeignKeyDefineMissing()) continue;

                if (attr.getIsComplex()) {
                    ComplexAttribute complex = (ComplexAttribute) attr;
                    String connector = complex.getMappingConnectionChar() == Character.MIN_VALUE
                            ? "" : complex.getTargetField() + complex.getMappingConnectionChar();
                    for (Attribute subAttribute : complex.getComplexType().getAttributes()) {
                        final Attribute sub = subAttribute;
                        final ComplexAttribute complexAttribute = complex;
                        String field = connector + sub.getTargetField();
                        columns.add(new BatchInsertColumn(field, o -> {
                            Object complexValue = complexAttribute.getValueGetter().getValue(o);
                            //复杂属性为null时各子列写NULL
                            return complexValue == null ? null : sub.getValueGetter().getValue(complexValue);
                        }));
                    }
                    continue;
                }

                final Attribute attribute = attr;
                columns.add(new BatchInsertColumn(attr.getTargetField(), o -> attribute.getValueGetter().getValue(o)));
            } else if (element instanceof AssociationEnd) {
                //只有独立映射的关联型 关联端外键才是本表自己的列
                if (!(objectType instanceof AssociationType)) continue;
                AssociationType associationType = (AssociationType) objectType;
                if (!associationType.getIndependent()) continue;

                AssociationEnd end = (AssociationEnd) element;
                for (AssociationEndMapping mapping : end.getMappings()) {
                    final AssociationEnd associationEnd = end;
                    final String keyAttribute = mapping.getKeyAttribute();
                    columns.add(new BatchInsertColumn(mapping.getTargetField(),
                            o -> associationEnd.getKeyAttributeValue(o, keyAttribute)));
                }
            }
        }

        if (objectType instanceof EntityType) {
            EntityType entityType = (EntityType) objectType;
            if (entityType.getKeyIsSelfIncreased() && !entityType.getKeyFields().isEmpty()) {
                keyTargetField = entityType.getKeyFields().get(0);
                Attribute keyAttribute = entityType.findAttributeByTargetField(keyTargetField);
                keyType = keyAttribute == null ? null : keyAttribute.getDataType();
                for (int i = 0; i < columns.size(); i++)
                    if (columns.get(i).getTargetField().equals(keyTargetField)) {
                        keyIndex = i;
                        break;
                    }
                hasSelfIncreasedKey = true;
            }
        }

        return new BatchInsertMetadata(objectType.getTargetTable(), columns, hasSelfIncreasedKey, keyTargetField,
                keyType, keyIndex);
    }

    /**
     * 获取目标表名
     *
     * @return 目标表名
     */
    public String getTargetTable() {
        return this.targetTable;
    }

    /**
     * 获取参与插入的列集合
     *
     * @return 参与插入的列集合
     */
    public List<BatchInsertColumn> getColumns() {
        return this.columns;
    }

    /**
     * 获取是否存在自增主键
     *
     * @return 是否存在自增主键
     */
    public boolean getHasSelfIncreasedKey() {
        return this.hasSelfIncreasedKey;
    }

    /**
     * 获取自增主键的目标字段名
     *
     * @return 自增主键的目标字段名
     */
    public String getKeyTargetField() {
        return this.keyTargetField;
    }

    /**
     * 获取自增主键的类型
     *
     * @return 自增主键的类型
     */
    public Class<?> getKeyType() {
        return this.keyType;
    }

    /**
     * 获取自增主键在列集合中的下标
     *
     * @return 自增主键在列集合中的下标
     */
    public int getKeyIndex() {
        return this.keyIndex;
    }
}
