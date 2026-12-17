/*
┌──────────────────────────────────────────────────────────────┐
│　描   述：ODM验证器,用于验证ODM的合法性.
│　作   者：Obase开发团队
│　版权所有：武汉乐程软工科技有限公司
│　创建时间：2026-9-20 16:38:11
└──────────────────────────────────────────────────────────────┘
*/
package io.obase.core.odm;

import io.obase.core.odm.builder.ModelBuilder;
import io.obase.core.odm.builder.ModelConfigurationSnapshot;
import io.obase.core.odm.builder.TypeConfigurationRegistration;
import io.obase.core.odm.builder.implicitAssociationConfigor.AssociationConfiguratorBuilder;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * ODM验证器,用于验证ODM的合法性
 */
public abstract class OdmValidator {

    /**
     * 进行验证,返回验证结果
     *
     * @return 验证结果 未通过时为完整性检查错误信息 通过时为完整模型信息
     */
    public ValidationResult validate() {
        //创建模型建造器 不指定上下文
        ModelBuilder modelBuilder = new ModelBuilder(null);
        //创建模型配置
        this.createModel(modelBuilder);
        //强制开启完整性检查
        modelBuilder.hasIntegrityCheck(true);
        //在建造模型之前生成配置项快照 保证完整性检查未通过时也能审阅配置
        ModelConfigurationSnapshot configuration = modelBuilder.createConfigurationSnapshot();

        try {
            //开始创建模型
            ObjectDataModel model = modelBuilder.build();
            //使用模型查看器输出模型信息
            StringBuilder message = ObjectDataModelViewer.getFullObjectDataModelMappingView(model);

            return new ValidationResult(true, message.toString(), model, configuration);
        } catch (IntegrityCheckFailException exception) {
            StringBuilder messageBuilder = new StringBuilder();
            //遍历错误信息字典 生成错误信息
            for (Map.Entry<String, List<String>> errMessage : exception.getErrorMessageDictionary().entrySet()) {
                //类型名称和此类型下的错误个数
                messageBuilder.append("类型").append(errMessage.getKey()).append("存在").append(errMessage.getValue().size()).append("个完整性检查错误:").append(System.lineSeparator());
                //遍历此类型下的所有错误信息 依次输出
                int seq = 1;
                for (String message : errMessage.getValue())
                    messageBuilder.append(seq++).append(". ").append(message).append(System.lineSeparator());
                //类型之间空一行 便于查看
                messageBuilder.append(System.lineSeparator());
            }

            return new ValidationResult(false, messageBuilder.toString(), null, configuration);
        }
    }

    /**
     * 使用指定的建模器创建对象数据模型
     *
     * @param modelBuilder 对象数据模型建造器
     */
    protected abstract void createModel(ModelBuilder modelBuilder);

    /**
     * 验证结果
     */
    public static class ValidationResult {

        /**
         * 是否验证通过
         */
        private final boolean isValid;

        /**
         * 验证结果信息
         */
        private final String message;

        /**
         * 验证通过时生成的对象数据模型
         */
        private final ObjectDataModel model;

        /**
         * 验证时建模器的配置项快照
         */
        private final ModelConfigurationSnapshot configuration;

        /**
         * 创建验证结果
         *
         * @param isValid 是否验证通过
         * @param message 验证结果信息
         */
        ValidationResult(boolean isValid, String message, ObjectDataModel model, ModelConfigurationSnapshot configuration) {
            this.isValid = isValid;
            this.message = message;
            this.model = model;
            this.configuration = configuration;
        }

        /**
         * 获取是否验证通过
         *
         * @return 是否验证通过
         */
        public boolean getIsValid() {
            return this.isValid;
        }

        /**
         * 获取验证结果信息
         *
         * @return 验证结果信息
         */
        public String getMessage() {
            return this.message;
        }

        /**
         * 获取验证通过时生成的对象数据模型；验证未通过时为null
         * 可用于审阅模型的类型、元素与映射信息
         *
         * @return 对象数据模型
         */
        public ObjectDataModel getModel() {
            return this.model;
        }

        /**
         * 获取验证时建模器的配置项快照
         * 无论验证是否通过都会提供，可用于审阅配置项是否存在重复、互相覆盖或被忽略的情况
         *
         * @return 配置项快照
         */
        public ModelConfigurationSnapshot getConfiguration() {
            return this.configuration;
        }

        /**
         * 以 JSON 形式输出验证结果摘要
         * 摘要只保留需要优先处理的内容：是否通过、消息首行、模型规模、配置项快照中的重复/冗余统计以及问题列表
         *
         * @return JSON 格式的结果摘要
         */
        @Override
        public String toString() {
            StringBuilder builder = new StringBuilder(512);
            builder.append('{').append(System.lineSeparator());
            builder.append("  \"isValid\": ").append(this.isValid ? "true" : "false").append(',').append(System.lineSeparator());
            builder.append("  \"message\": ");
            appendJsonString(builder, summarizeMessage(this.message));
            builder.append(',').append(System.lineSeparator());

            //模型摘要 验证未通过时模型为null
            builder.append("  \"model\": ");
            if (this.model == null) {
                builder.append("null");
            } else {
                List<EntityType> entityTypes = new ArrayList<>();
                int complexTypes = 0;
                int associationTypes = 0;
                int elements = 0;
                for (StructuralType type : this.model.getTypes()) {
                    if (type instanceof EntityType) entityTypes.add((EntityType) type);
                    else if (type instanceof ComplexType) complexTypes++;
                    else if (type instanceof AssociationType) associationTypes++;
                    elements += type.getElements().size();
                }

                int associationReferences = 0;
                for (EntityType entityType : entityTypes)
                    for (TypeElement element : entityType.getElements())
                        if (element instanceof AssociationReference) associationReferences++;

                builder.append('{').append(System.lineSeparator());
                builder.append("    \"types\": ").append(this.model.getTypes().size()).append(',').append(System.lineSeparator());
                builder.append("    \"entityTypes\": ").append(entityTypes.size()).append(',').append(System.lineSeparator());
                builder.append("    \"complexTypes\": ").append(complexTypes).append(',').append(System.lineSeparator());
                builder.append("    \"associationTypes\": ").append(associationTypes).append(',').append(System.lineSeparator());
                builder.append("    \"elements\": ").append(elements).append(',').append(System.lineSeparator());
                builder.append("    \"associationReferences\": ").append(associationReferences).append(System.lineSeparator());
                builder.append("  }");
            }

            builder.append(',').append(System.lineSeparator());

            //配置项快照摘要 无论验证是否通过都有
            builder.append("  \"configuration\": ");
            if (this.configuration == null) {
                builder.append("null");
            } else {
                builder.append('{').append(System.lineSeparator());
                builder.append("    \"typeConfigurations\": ").append(this.configuration.getTypeConfigurations().size()).append(',').append(System.lineSeparator());
                builder.append("    \"registrations\": ").append(this.configuration.getRegistrations().size()).append(',').append(System.lineSeparator());
                builder.append("    \"implicitAssociationBlocks\": ").append(this.configuration.getImplicitAssociationConfigurators().size()).append(',').append(System.lineSeparator());
                builder.append("    \"duplicateImplicitAssociations\": ").append(this.countDuplicateImplicitAssociations()).append(',').append(System.lineSeparator());
                builder.append("    \"ignoredTypes\": ").append(this.configuration.getIgnoredTypes().size()).append(',').append(System.lineSeparator());
                builder.append("    \"ignoredAndConfigured\": ").append(this.countIgnoredAndConfigured()).append(System.lineSeparator());
                builder.append("  }");
            }

            builder.append(',').append(System.lineSeparator());

            //问题列表 按优先处理的顺序输出
            builder.append("  \"issues\": [");
            List<String> issues = this.collectIssues();
            if (issues.isEmpty()) {
                builder.append(']');
            } else {
                builder.append(System.lineSeparator());
                for (int i = 0; i < issues.size(); i++) {
                    builder.append("    ");
                    appendJsonString(builder, issues.get(i));
                    if (i < issues.size() - 1) builder.append(',');
                    builder.append(System.lineSeparator());
                }

                builder.append("  ]");
            }

            builder.append(System.lineSeparator());
            builder.append('}');
            return builder.toString();
        }

        /**
         * 统计端标签重复的隐式关联块数量
         */
        private int countDuplicateImplicitAssociations() {
            if (this.configuration == null) return 0;
            Map<String, Integer> tags = new LinkedHashMap<>();
            for (AssociationConfiguratorBuilder configurator : this.configuration.getImplicitAssociationConfigurators()) {
                //端数不足两个的块在建造时会报错 不计入重复统计
                if (configurator.getEndCount() < 2) continue;
                String tag = safeEndsTag(configurator);
                if (tag == null || tag.isEmpty()) continue;
                tags.put(tag, tags.getOrDefault(tag, 0) + 1);
            }

            int count = 0;
            for (Integer value : tags.values()) if (value > 1) count++;
            return count;
        }

        /**
         * 统计既在忽略名单中又被配置的类型数量
         */
        private int countIgnoredAndConfigured() {
            if (this.configuration == null) return 0;
            int count = 0;
            for (Class<?> type : this.configuration.getIgnoredTypes())
                if (this.configuration.getTypeConfigurations().containsKey(type)) count++;
            return count;
        }

        /**
         * 收集需要优先处理的问题
         */
        private List<String> collectIssues() {
            List<String> issues = new ArrayList<>();
            //验证未通过时先报完整性检查的第一条错误
            if (!this.isValid) {
                String firstLine = firstLine(this.message);
                if (!firstLine.isEmpty()) issues.add("完整性检查未通过: " + firstLine);
            }

            if (this.configuration != null) {
                //同一类型被重复登记
                Map<Class<?>, List<TypeConfigurationRegistration>> registrations = new LinkedHashMap<>();
                for (TypeConfigurationRegistration registration : this.configuration.getRegistrations())
                    if (registration.getClrType() != null)
                        registrations.computeIfAbsent(registration.getClrType(), p -> new ArrayList<>()).add(registration);

                for (Map.Entry<Class<?>, List<TypeConfigurationRegistration>> entry : registrations.entrySet()) {
                    if (entry.getValue().size() > 1)
                        issues.add("重复登记: " + entry.getKey().getSimpleName() + " 被登记 " + entry.getValue().size() + " 次");

                    //同一类型从不同入口登记 后写的配置项覆盖了先写的
                    Set<String> entries = new LinkedHashSet<>();
                    for (TypeConfigurationRegistration registration : entry.getValue()) entries.add(registration.getEntry());
                    if (entries.size() > 1)
                        issues.add("入口混用: " + entry.getKey().getSimpleName() + " 的配置入口出现了 " + String.join("/", entries));
                }

                //同一组关联端配置了多个隐式关联块
                Map<String, Integer> tags = new LinkedHashMap<>();
                for (AssociationConfiguratorBuilder configurator : this.configuration.getImplicitAssociationConfigurators()) {
                    if (configurator.getEndCount() < 2) continue;
                    String tag = safeEndsTag(configurator);
                    if (tag == null || tag.isEmpty()) continue;
                    tags.put(tag, tags.getOrDefault(tag, 0) + 1);
                }

                for (Map.Entry<String, Integer> entry : tags.entrySet())
                    if (entry.getValue() > 1)
                        issues.add("隐式关联重复: 端标签 " + entry.getKey() + " 共有 " + entry.getValue() + " 块");

                //类型既被忽略又被配置 配置实际不会生效
                for (Class<?> type : this.configuration.getIgnoredTypes())
                    if (this.configuration.getTypeConfigurations().containsKey(type))
                        issues.add("配置被忽略覆盖: " + type.getSimpleName() + " 既被Ignore又被配置");
            }

            //模型建成后找没有被任何实体导航使用的关联型
            if (this.model != null) {
                Set<Class<?>> referencedTypes = new HashSet<>();
                for (StructuralType type : this.model.getTypes()) {
                    if (!(type instanceof EntityType)) continue;
                    for (TypeElement element : type.getElements())
                        if (element instanceof AssociationReference) {
                            AssociationType associationType = ((AssociationReference) element).getAssociationType();
                            if (associationType != null) referencedTypes.add(associationType.getClrType());
                        }
                }

                for (StructuralType type : this.model.getTypes()) {
                    if (!(type instanceof AssociationType)) continue;
                    if (!referencedTypes.contains(type.getClrType()))
                        issues.add("孤儿关联型: " + type.getName() + " 未被任何实体型的关联引用使用");
                }
            }

            return issues;
        }

        /**
         * 安全地获取隐式关联建造器的端标签
         */
        private static String safeEndsTag(AssociationConfiguratorBuilder configurator) {
            try {
                return configurator.getEndsTag();
            } catch (RuntimeException exception) {
                return null;
            }
        }

        /**
         * 取消息的首行
         */
        private static String firstLine(String message) {
            if (message == null || message.isEmpty()) return "";
            int index = message.indexOf('\n');
            String line = index < 0 ? message : message.substring(0, index);
            return line.replace("\r", "").trim();
        }

        /**
         * 摘要消息 只保留首行 过长时截断
         */
        private static String summarizeMessage(String message) {
            if (message == null || message.isEmpty()) return "";
            String[] lines = message.replace("\r\n", "\n").split("\n", -1);
            String first = lines[0].trim();
            if (first.length() > 200) first = first.substring(0, 200) + "…";
            return lines.length > 1 ? first + " …（共" + lines.length + "行）" : first;
        }

        /**
         * 追加 JSON 字符串 对引号 反斜杠 换行与控制字符进行转义
         */
        private static void appendJsonString(StringBuilder builder, String value) {
            builder.append('"');
            if (value != null) {
                for (int i = 0; i < value.length(); i++) {
                    char ch = value.charAt(i);
                    switch (ch) {
                        case '"':
                            builder.append("\\\"");
                            break;
                        case '\\':
                            builder.append("\\\\");
                            break;
                        case '\n':
                            builder.append("\\n");
                            break;
                        case '\r':
                            builder.append("\\r");
                            break;
                        case '\t':
                            builder.append("\\t");
                            break;
                        default:
                            if (ch < ' ') builder.append("\\u").append(String.format("%04x", (int) ch));
                            else builder.append(ch);
                            break;
                    }
                }
            }

            builder.append('"');
        }
    }
}
