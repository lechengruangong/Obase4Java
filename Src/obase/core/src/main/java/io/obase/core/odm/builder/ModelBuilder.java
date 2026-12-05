/*
┌──────────────────────────────────────────────────────────────┐
│　描   述：建模器,提供配置对象数据模型的配置方法.
│　作   者：Obase开发团队
│　版权所有：武汉乐程软工科技有限公司
│　创建时间：2025-11-24 15:16:01
└──────────────────────────────────────────────────────────────┘
*/
package io.obase.core.odm.builder;

import io.obase.common.FunctionWithOneArg;
import io.obase.common.ObjectReferencePack;
import io.obase.core.ObjectContext;
import io.obase.core.common.ObaseIntrospector;
import io.obase.core.common.Property;
import io.obase.core.common.Utils;
import io.obase.core.expression.MethodChecker;
import io.obase.core.odm.*;
import io.obase.core.odm.builder.implicitAssociationConfigor.AssociationConfiguratorBuilder;
import io.obase.core.odm.builder.serialization.SerializationEntityConfiguration;
import io.obase.core.odm.builder.serialization.SerializationEntityConfigurationGeneric;
import io.obase.core.odm.serialization.SerializationEntity;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.util.*;
import java.util.stream.Collectors;

/**
 * 建模器，用于存储模型元数据，并可以依据这些元数据生成对象数据模型。
 * 对应于对象数据模型的实体型、复杂类型和关联型，建模器包含实体型配置项、复杂类型配置项和关联型配置项，各类型的元数据即存储于这三种类型配置项中。
 * 各类型配置项又包含相应元素配置项：属性配置项、关联引用配置项、关联端配置项，分别存储属性、关联引用和关联端的元数据。
 * build方法本身只负责构建对象数据模型，不执行反射建模；由上下文在注册模型时（通常在CreateModel中）依据配置项进行反射建模。
 * 此外，建模器会自动生成对象类型的派生代理类型，该派生类型实现IIntervener接口以允许第三方介入者介入对象行为。
 */
public class ModelBuilder {

    /**
     * 隐式关联型配置器的建造器集合
     */
    private final List<AssociationConfiguratorBuilder> associationConfiguratorBuilders = new ArrayList<>();
    /**
     * 配置项登记记录
     */
    private final List<TypeConfigurationRegistration> registrations = new ArrayList<>();
    /**
     * 所属的上下文类型
     */
    private final Class<? extends ObjectContext> contextType;
    /**
     * 存储从程序集解析类型过程中应忽略的类型
     */
    private final HashSet<Class<?>> ignoredTypes = new HashSet<>();
    /**
     * 代理类型生成管道建造器
     */
    private final ProxyTypeGenerationPipelineBuilder proxyTypeGenerationPipelineBuilder;
    /**
     * 类型解析管道构造器
     */
    private final TypeAnalyticPipelineBuilder typeAnalyticPipelineBuilder;
    /**
     * 类型成员解析管道建造器
     */
    private final TypeMemberAnalyticPipelineBuilder typeMemberAnalyticPipelineBuilder;
    /**
     * 补充配置管道建造器
     */
    private ComplementConfigurationPipelineBuilder complementConfigurationPipelineBuilder;
    /**
     * 补充配置器
     */
    private IComplementConfigurator complementConfigurator;
    /**
     * 模型默认的存储标记
     */
    private StorageSymbol defaultStorageSymbol = StorageSymbols.getCurrent().getDefault();

    /**
     * 指示是否进行完整性检查
     */
    private boolean integrityCheck = true;

    /**
     * 对象数据模型
     */
    private ObjectDataModel objectDataModel;

    /**
     * 代理类型生成器
     */
    private IProxyTypeGenerator proxyTypeGenerator;

    /**
     * 序列化模型类型字典
     */
    private HashMap<Class<?>, SerializationEntityConfiguration> serializationTypes;

    /**
     * 类型解析器
     */
    private ITypeAnalyzer typeAnalyzer;

    /**
     * 值为StructuralTypeConfiguration{TStructural}
     */
    private HashMap<Class<?>, StructuralTypeConfiguration<?>> typeConfigs;

    /**
     * 类型元素生成器
     */
    private ITypeMemberAnalyzer typeMemberAnalyzer;

    /**
     * 初始化ModelBuilder的新实例
     * 构造函数会为四条管道（代理类型生成、类型成员解析、类型解析、补充配置）注册默认实现，
     * 并在上下文不为null时把上下文类型的类加载器注册为Obase使用的类加载器
     *
     * @param context 上下文实例，可以为null（此时不设置上下文类型与类加载器，用于直接建造模型，如ODM验证器）
     */
    public ModelBuilder(ObjectContext context) {
        //实例化代理类型生成管道建造器，并自动添加默认的生成器。
        this.proxyTypeGenerationPipelineBuilder = new ProxyTypeGenerationPipelineBuilder();
        this.proxyTypeGenerationPipelineBuilder.use(DefaultProxyTypeGenerator::new);
        //实例化类型成员解析管道建造器，并自动添加默认的解析器。
        this.typeMemberAnalyticPipelineBuilder = new TypeMemberAnalyticPipelineBuilder();
        this.typeMemberAnalyticPipelineBuilder.use(next -> new DefaultTypeMemberAnalyzer(this, next));
        //实例化类型解析管道建造器，并自动添加默认的解析器。
        this.typeAnalyticPipelineBuilder = new TypeAnalyticPipelineBuilder();
        this.typeAnalyticPipelineBuilder.use(p -> new DefaultTypeAnalyzer(this.ignoredTypes, this, p));
        //实例化补充管道建造器，并自动添加默认的解析器。
        this.complementConfigurationPipelineBuilder = new ComplementConfigurationPipelineBuilder();
        this.complementConfigurationPipelineBuilder.use(DefaultComplementConfigurator::new);
        //保存上下文类型 和 类加载器
        //上下文可以为空 以便在没有上下文的情况下直接建造模型(如ODM验证器)
        this.contextType = context == null ? null : context.getClass();
        if (this.contextType != null)
            this.hasClassLoader(this.contextType.getClassLoader());
    }

    /**
     * 类型配置项字典
     *
     * @return 类型配置项字典
     */
    private HashMap<Class<?>, StructuralTypeConfiguration<?>> getTypeConfigs() {
        if (this.typeConfigs == null)
            this.typeConfigs = new LinkedHashMap<>();
        return this.typeConfigs;
    }

    /**
     * 序列化类型配置项字典
     *
     * @return 序列化类型配置项字典
     */
    private HashMap<Class<?>, SerializationEntityConfiguration> getSerializationTypes() {
        if (this.serializationTypes == null)
            this.serializationTypes = new LinkedHashMap<>();
        return this.serializationTypes;
    }

    /**
     * 获取上下文类型
     *
     * @return 上下文类型，构造建模器时未传入上下文则为null
     */
    public Class<? extends ObjectContext> getContextType() {
        return this.contextType;
    }

    /**
     * 获取类型配置项字典，键为Java类型，值为该类型的配置项
     * 同一类型被多次配置时，此处只会保留最后一次生效的配置项，重复与覆盖情况请查看getConfigurationRegistrations方法
     *
     * @return 类型配置项字典
     */
    public Map<Class<?>, StructuralTypeConfiguration<?>> getTypeConfigurations() {
        return Collections.unmodifiableMap(this.getTypeConfigs());
    }

    /**
     * 获取隐式关联型配置器的建造器集合，每调用一次association方法就会新增一个元素
     *
     * @return 隐式关联型配置器的建造器集合
     */
    public List<AssociationConfiguratorBuilder> getImplicitAssociationConfigurators() {
        return Collections.unmodifiableList(this.associationConfiguratorBuilders);
    }

    /**
     * 获取被忽略的类型集合
     *
     * @return 被忽略的类型集合
     */
    public Set<Class<?>> getIgnoredTypes() {
        return Collections.unmodifiableSet(this.ignoredTypes);
    }

    /**
     * 获取配置项登记记录，按登记顺序排列
     * 用于判断同一类型是否被重复配置，或被后写的配置覆盖
     *
     * @return 配置项登记记录
     */
    public List<TypeConfigurationRegistration> getConfigurationRegistrations() {
        return Collections.unmodifiableList(this.registrations);
    }

    /**
     * 生成当前配置项状态的快照
     * 可在建造模型前后随时调用，用于审阅配置项是否存在重复、互相覆盖或被忽略的情况
     *
     * @return 配置项快照
     */
    public ModelConfigurationSnapshot createConfigurationSnapshot() {
        return new ModelConfigurationSnapshot(new LinkedHashMap<>(this.getTypeConfigs()),
                new ArrayList<>(this.associationConfiguratorBuilders), new LinkedHashSet<>(this.ignoredTypes),
                new ArrayList<>(this.registrations));
    }

    /**
     * 记录一次配置项登记
     *
     * @param clrType 配置项对应的Java类型，隐式关联块传null
     * @param entry   配置入口名称
     */
    private void recordRegistration(Class<?> clrType, String entry) {
        this.registrations.add(new TypeConfigurationRegistration(clrType, entry, this.registrations.size() + 1));
    }

    /**
     * 启动一个实体型配置项，如果要启动的实体型配置项未创建则新建一个；若该类型此前被配置为其他类型，则替换为实体型配置项。
     * 类型参数TEntity指定该实体型对应的Java类型（即对象系统中的类型），在建模器中它是配置项的键。
     *
     * @param entityClass 对应的Java类型
     * @return 实体型配置
     */
    public <TEntity> EntityTypeConfiguration<TEntity> entity(Class<TEntity> entityClass) {
        //记录配置项登记
        this.recordRegistration(entityClass, "Entity");
        //注册所有的getter和setter
        MethodChecker.registerClassMethod(entityClass);
        if (!this.getTypeConfigs().containsKey(entityClass))
            this.getTypeConfigs().put(entityClass, new EntityTypeConfiguration<>(entityClass, this));
        //如果已配置的不是实体 就新建一个
        if (!(this.getTypeConfigs().get(entityClass) instanceof EntityTypeConfiguration)) {
            this.getTypeConfigs().put(entityClass, new EntityTypeConfiguration<>(entityClass, this));
        }
        return (EntityTypeConfiguration<TEntity>) this.getTypeConfigs().get(entityClass);
    }

    /**
     * 启动一个复杂类型配置项，如果要启动的复杂类型配置项未创建则新建一个；若该类型此前被配置为其他类型，则替换为复杂类型配置项。
     * 类型参数TComplex指定该复杂类型对应的Java类型（即对象系统中的类型），在建模器中它是配置项的键。
     *
     * @param complexClass 对应的Java类型
     * @return 复杂类型配置
     */
    public <TComplex> ComplexTypeConfiguration<TComplex> complex(Class<TComplex> complexClass) {
        //记录配置项登记
        this.recordRegistration(complexClass, "Complex");
        MethodChecker.registerClassMethod(complexClass);
        if (!this.getTypeConfigs().containsKey(complexClass))
            this.getTypeConfigs().put(complexClass, new ComplexTypeConfiguration<>(complexClass, this));
        //如果已配置的不是复杂类型 就新建一个
        if (!(this.getTypeConfigs().get(complexClass) instanceof ComplexTypeConfiguration)) {
            this.getTypeConfigs().put(complexClass, new ComplexTypeConfiguration<>(complexClass, this));
        }
        return (ComplexTypeConfiguration<TComplex>) this.getTypeConfigs().get(complexClass);
    }

    /**
     * 启动一个关联型配置项，如果要启动的关联型配置项未创建则新建一个；若该类型此前被配置为其他类型，则替换为关联型配置项。
     * 类型参数TAssociation指定该关联型对应的Java类型（即对象系统中的类型），在建模器中它是配置项的键。
     * 使用此方法启动的关联型配置项将来生成的关联型为显式关联。
     *
     * @param associationType 关联型
     * @return 关联型配置项
     */
    public <TAssociation> AssociationTypeConfiguration<TAssociation> association(Class<TAssociation> associationType) {
        //记录配置项登记
        this.recordRegistration(associationType, "Association");
        MethodChecker.registerClassMethod(associationType);
        if (!this.getTypeConfigs().containsKey(associationType))
            this.getTypeConfigs().put(associationType, new AssociationTypeConfiguration<>(associationType, this));
        //如果已配置的不是显式关联类型 就新建一个
        if (!(this.getTypeConfigs().get(associationType) instanceof AssociationTypeConfiguration)) {
            this.getTypeConfigs().put(associationType, new AssociationTypeConfiguration<>(associationType, this));
        }
        return (AssociationTypeConfiguration<TAssociation>) this.getTypeConfigs().get(associationType);
    }

    /**
     * 启动一个隐式关联型配置器的建造器
     * 注意:每次调用此方法都会返回一个新的建造器
     *
     * @return 隐式关联型配置的建造器
     */
    public AssociationConfiguratorBuilder association() {
        //记录配置项登记 隐式关联块没有对应的Java类型
        this.recordRegistration(null, "Association()");
        AssociationConfiguratorBuilder builder = new AssociationConfiguratorBuilder(this);
        this.associationConfiguratorBuilders.add(builder);
        return builder;
    }

    /**
     * 启动一个新的序列化实体型配置项，如果要启动的序列化实体型配置项未创建则新建一个；已创建时返回已存在的配置项。
     *
     * @param entityClass 序列化实体型类型
     * @param <TEntity>   序列化实体型类型
     * @return 配置项
     */
    public <TEntity> SerializationEntityConfigurationGeneric<TEntity> serializationEntity(Class<TEntity> entityClass) {
        //注册所有的getter和setter
        MethodChecker.registerClassMethod(entityClass);
        if (!this.getSerializationTypes().containsKey(entityClass))
            this.getSerializationTypes().put(entityClass, new SerializationEntityConfigurationGeneric<>(entityClass, this));
        //如果已配置的不是实体 就新建一个
        if (this.getSerializationTypes().get(entityClass) == null) {
            this.getSerializationTypes().put(entityClass, new SerializationEntityConfigurationGeneric<>(entityClass, this));
        }
        return (SerializationEntityConfigurationGeneric<TEntity>) this.getSerializationTypes().get(entityClass);
    }

    /**
     * 生成对象数据模型（使用默认的存储标记，不执行模型结构映射）。
     * 第一步，根据已配置的序列化实体生成序列化模型并做完整性检查，然后生成各条处理管道；
     * 第二步，构建隐式关联型配置项，并将类型配置项按复杂类型、实体型（按继承链）、关联型的顺序排序，
     * 依次执行类型解析管道、创建类型实例并做继承与代理类型处理，再执行类型成员解析管道、创建类型元素并做补充配置；
     * 最后补全未配置存储标记的类型的存储标记，并执行完整性检查。
     * 模型在首次调用时构建，后续调用直接返回已构建的模型（此时不再重复建模，但仍会重新执行存储标记补全）。
     *
     * @return 对象数据模型
     */
    public ObjectDataModel build() {
        return this.build(null);
    }

    /**
     * 生成对象数据模型，并在模型构建后（或模型已存在时）执行指定的模型结构映射。
     * 构建过程与无参的build()一致；每次调用本方法时若executor不为null，都会对其执行一次execute。
     *
     * @param executor 模型结构映射执行器，可以为null
     * @return 对象数据模型
     */
    public ObjectDataModel build(IStructMappingExecutor executor) {
        if (this.objectDataModel == null) {
            this.objectDataModel = new ObjectDataModel();

            //忽略被忽略的类
            for (Class<?> ignored : this.ignoredTypes) {
                this.typeConfigs.remove(ignored);
            }

            //根据注册的序列化模型配置 生成序列化模型
            for (SerializationEntityConfiguration item : this.getSerializationTypes().values()) {
                //创建模型
                SerializationEntity serializationEntity = item.create();
                //添加到序列化对象数据模型
                this.objectDataModel.getSerializationModel().addType(serializationEntity);
            }

            //完整性检查
            if (this.integrityCheck) {
                Map<String, List<String>> errDictionary = new HashMap<>();
                for (SerializationEntity item : this.objectDataModel.getSerializationModel().getTypes()) {
                    item.integrityCheck(errDictionary);
                }
                //如果检查中出现错误信息 抛出特定异常
                //序列化对象数据模型(SODM)的错误信息添加对应的前缀 便于区分
                if (errDictionary.values().size() > 0)
                    throw new IntegrityCheckFailException(errDictionary, IntegrityCheckFailException.SODM_MESSAGE_PREFIX);
            }

            //生成管道
            this.generatePipeLine();

            //遍历配置项 创建隐式关联配置器
            for (StructuralTypeConfiguration<?> item : this.getTypeConfigs().values())
                item.createImplicitAssociationConfiguration();

            //生成隐式关联
            for (AssociationConfiguratorBuilder builder : this.associationConfiguratorBuilders) {
                StructuralTypeConfiguration<?> structuralTypeConfiguration = builder.build();
                //加入配置
                if (structuralTypeConfiguration != null)
                    this.addConfiguration(structuralTypeConfiguration);
                //设置关联型
                for (io.obase.core.odm.builder.implicitAssociationConfigor.AssociationEndConfiguration endConfiguration : builder.getEndConfigurations()) {
                    endConfiguration.setAssociationType(structuralTypeConfiguration);
                }
            }

            //排序 将实体型放置于关联型之前
            HashMap<Class<?>, StructuralTypeConfiguration<?>> typeConfigs = this.getTypeConfigs().entrySet().stream().sorted((p1, p2) -> this.comparison(p1.getValue(), p2.getValue()))
                    .collect(LinkedHashMap::new, (m, i) -> m.put(i.getKey(), i.getValue()), Map::putAll);

            //遍历配置项 创建结构化类型配置
            for (StructuralTypeConfiguration<?> item : typeConfigs.values()) {
                //处理类型解析管道
                item.reflectionModeling(this.typeAnalyzer);
                //创建模型
                StructuralType structuralType = item.create(this.objectDataModel);
                //添加到对象数据模型
                this.objectDataModel.addType(structuralType);
            }
            //遍历配置项 创建类型元素配置
            for (StructuralTypeConfiguration<?> item : typeConfigs.values()) {
                //反射生成元素配置项
                item.reflectionModeling(this.typeMemberAnalyzer);
                //创建类型元素
                item.createElements(this.objectDataModel);
                //配置元素
                item.configure(this.objectDataModel);
            }

            HashMap<ObjectType, StructuralTypeConfiguration<?>> deriving = new HashMap<>();
            //处理继承关系
            for (Class<?> item : typeConfigs.keySet()) {
                //取出对象类型模型
                ObjectType objectType = this.objectDataModel.getObjectType(item);

                //检查一下是否配置了继承 如果配置了 把基类存下来
                if (objectType != null && objectType.getDerivingFrom() != null) {

                    //取出基类
                    ObjectType derivingFrom = (ObjectType) objectType.getDerivingFrom();
                    //检查基类是否配置了类型判别器
                    if (this.typeConfigs.get(derivingFrom.getClrType()).getConcreteTypeDiscriminator() == null) {
                        //没有 则使用内置的判别器
                        HashMap<String, StructuralType> chainCodes = this.getDerivingConcreteTypeValue(derivingFrom);
                        typeConfigs.get(derivingFrom.getClrType()).setConcreteTypeDiscriminator(new ConcreteTypeDiscriminator(chainCodes));
                    }

                    //存下来 之后设置具体类型判别器
                    if (!deriving.containsKey(derivingFrom))
                        deriving.put(derivingFrom, typeConfigs.get(derivingFrom.getClrType()));
                }
            }

            //遍历配置项  处理代理类型
            for (Class<?> item : typeConfigs.keySet()) {
                //取出对象类型模型
                ObjectType objectType = this.objectDataModel.getObjectType(item);

                //如果此配置项为IObjectTypeConfigurator
                if (this.getTypeConfigs().get(item) instanceof IObjectTypeConfigurator) {
                    IObjectTypeConfigurator objectTypeConfigurator = (IObjectTypeConfigurator) this.getTypeConfigs().get(item);
                    //是否配置触发器
                    if (this.shouldCreateProxyType(this.proxyTypeGenerator, objectType, objectTypeConfigurator)) {
                        //生成代理类对象
                        Class<?> proxyType = this.getTypeConfigs().get(item).createProxyType(this.proxyTypeGenerator);
                        IInstanceConstructor ctorObj = this.createConstructor(proxyType, objectType.getConstructor());
                        //反持久化对象构造器
                        objectType.setConstructor(ctorObj);
                        //新对象构造器
                        if (objectType.getNewInstanceConstructor() != null) {
                            //设置要构造的对象类型
                            objectType.getNewInstanceConstructor().setInstanceType(objectType);
                            //新对象构造器
                            IInstanceConstructor newCtorObj = this.createNewInstanceConstructor(proxyType, objectType.getNewInstanceConstructor());
                            //对象构造器
                            objectType.setNewInstanceConstructor(newCtorObj);
                        }
                        //生成代理类对象
                        objectType.setProxyType(proxyType);
                    }
                }

                //添加到对象数据模型
                if (objectType != null) {
                    this.objectDataModel.addType(objectType);
                    //检查一下构造器
                    if (objectType.getConstructor().getInstanceType() == null)
                        objectType.getConstructor().setInstanceType(objectType);
                    //处理一下外键保证机制
                    if (this.getTypeConfigs().get(item).getForeignKeyAdder() != null)
                        this.getTypeConfigs().get(item).getForeignKeyAdder().defineValueGetterAndSetter();
                    else
                        this.checkForeignKeyGuarantee(objectType);
                }
            }

            //处理具体类型判别器
            for (ObjectType objectType : deriving.keySet()) {
                objectType.setConcreteTypeDiscriminator(deriving.get(objectType).getConcreteTypeDiscriminator(), deriving.get(objectType).getTypeAttributeName());
            }

            //补充操作
            for (Class<?> item : typeConfigs.keySet()) {
                //执行补充操作
                this.getTypeConfigs().get(item).configureComplement(this.complementConfigurator);
            }

            //完整性检查
            if (this.integrityCheck) {
                Map<String, List<String>> errDictionary = new HashMap<>();
                for (StructuralType structuralType : this.objectDataModel.getTypes())
                    structuralType.integrityCheck(errDictionary);
                //对象数据模型(ODM)的错误信息添加对应的前缀 便于区分
                if (errDictionary.values().size() > 0)
                    throw new IntegrityCheckFailException(errDictionary, IntegrityCheckFailException.ODM_MESSAGE_PREFIX);
            }
        }

        //注册类型至表达式解析器 防止有漏掉的
        for (Class<?> clazz : this.objectDataModel.getStructuralTypes().keySet()) {
            try {
                MethodChecker.registerClassMethod(clazz);
                //探测所有get对象的返回值 加入枚举值
                List<Property> properties = ObaseIntrospector.getObaseBeanProperties(clazz);
                for (Property prop : properties) {
                    if (prop.getGetterMethod() != null && prop.getGetterMethod().getReturnType().isEnum()) {
                        MethodChecker.registerEnum(prop.getGetterMethod().getReturnType());
                    }
                }
            } catch (Exception ex) {
                throw new IllegalArgumentException("注册表达式解析宿主错误" + ex.getMessage(), ex);
            }
        }

        boolean hasFlag = false;
        //如果有任意类型未配置存储标记
        for (StructuralType structuralType : this.objectDataModel.getTypes().stream().filter(p -> p.getExtension(HeterogStorageExtension.class) == null).collect(Collectors.toList())) {
            hasFlag = true;
            HeterogStorageExtension extension = (HeterogStorageExtension) structuralType.addExtension(HeterogStorageExtension.class);
            extension.setStorageSymbol(this.defaultStorageSymbol);
        }

        if (hasFlag)
            this.objectDataModel.setStorageSymbol(this.defaultStorageSymbol);

        //如果有模型结构映射执行器 执行映射
        if (executor != null)
            executor.execute(this.objectDataModel);

        return this.objectDataModel;
    }

    /**
     * 获取某个结构化类型及其所有派生类的具体类型标记值与结构化类型的字典
     *
     * @param structuralType 根类型
     * @return 具体类型标记值与结构化类型的字典
     */
    private HashMap<String, StructuralType> getDerivingConcreteTypeValue(StructuralType structuralType) {
        //参与继承的类型必须配置了具体类型判别值 否则无法构造判别器 此处给出说明性异常
        if (structuralType.getConcreteTypeSign() == null || structuralType.getConcreteTypeSign().getItem2() == null) {
            //区分配置为继承却没有判别值 与 作为基类型却没有判别值 两种情形
            String reason = structuralType.getDerivingFrom() != null
                    ? "配置为继承" + structuralType.getDerivingFrom().getClrType().getName() + ",却没有配置具体类型判别值"
                    : "存在派生类型,作为基类型却没有配置具体类型判别值";
            throw new IllegalArgumentException(structuralType.getClrType().getName() + reason + "." +
                    "请先调用HasConcreteTypeDiscriminator配置判别字段,再调用HasConcreteTypeSign配置判别值," +
                    "例如:cfg.HasConcreteTypeDiscriminator(\"XxxType\");cfg.HasConcreteTypeSign(0);" +
                    "(抽象类型不会被创建,配置一个不会被使用的值即可)");
        }

        //加入自己的区分标记
        HashMap<String, StructuralType> result = new HashMap<>();
        result.put(structuralType.getConcreteTypeSign().getItem2().toString(), structuralType);
        for (StructuralType derivedType : structuralType.getDerivedTypes()) {
            //加入自己继承类的区分标记值
            HashMap<String, StructuralType> derivedResult = this.getDerivingConcreteTypeValue(derivedType);
            for (String key : derivedResult.keySet()) {
                if (!result.containsKey(key))
                    result.put(key, derivedResult.get(key));
            }
        }
        return result;
    }

    /**
     * 比较委托
     *
     * @param x 一个结构化配置
     * @param y 另一个结构化配置
     * @return 表示顺序的值
     */
    private int comparison(StructuralTypeConfiguration<?> x, StructuralTypeConfiguration<?> y) {
        //根据具体的Code进行比较
        int xCode = this.getStructuralTypeConfigurationType(x);
        int yCode = this.getStructuralTypeConfigurationType(y);

        return xCode - yCode;
    }

    /**
     * 具体的比较方法
     *
     * @param configuration 结构化配置
     * @return 结构化配置在继承链里的位置
     */
    private int getStructuralTypeConfigurationType(StructuralTypeConfiguration<?> configuration) {
        //复杂类型 返回0 实体型 返回继承链的Index 关联型返回50
        //可以处理最多50层继承
        if (configuration instanceof IEntityTypeConfigurator) {
            //获取配置的继承链
            List<StructuralTypeConfiguration<?>> chain = Utils.getDerivingConfigChain(configuration, this);
            //有继承的排在没有继承的后面
            return chain.indexOf(configuration) + 1;
        }
        if (configuration instanceof IAssociationTypeConfigurator) {
            return 50;
        }
        return 0;
    }

    /**
     * 生成管道
     */
    private void generatePipeLine() {
        //此三项有默认值 直接Build
        this.proxyTypeGenerator = this.proxyTypeGenerationPipelineBuilder.build();
        this.typeMemberAnalyzer = this.typeMemberAnalyticPipelineBuilder.build();
        this.typeAnalyzer = this.typeAnalyticPipelineBuilder.build();
        //此项无默认值 需判断空值
        if (this.complementConfigurationPipelineBuilder != null)
            this.complementConfigurator = this.complementConfigurationPipelineBuilder.build();

        //检查官方管道个数
        Map<String, Integer> checkDic = new HashMap<>();
        checkDic.put("io.obase.odm.annotation.AnnotatedMemberAnalyzer", 0);
        checkDic.put("io.obase.odm.annotation.AnnotatedTypeAnalyzer", 0);
        checkDic.put("io.obase.logical.deletion.ComplementConfigurator", 0);
        checkDic.put("io.obase.logical.deletion.TypeAnalyzer", 0);
        checkDic.put("io.obase.logical.deletion.ProxyTypeGenerator", 0);
        checkDic.put("io.obase.multi.tenant.ComplementConfigurator", 0);
        checkDic.put("io.obase.multi.tenant.TypeAnalyzer", 0);
        checkDic.put("io.obase.multi.tenant.ProxyTypeGenerator", 0);


        IProxyTypeGenerator currentProxy = this.proxyTypeGenerator;
        while (currentProxy != null) {
            String fullName = currentProxy.getClass().getName();
            if (checkDic.containsKey(fullName)) {
                checkDic.put(fullName, checkDic.get(fullName) + 1);
            }
            currentProxy = currentProxy.getNext();
        }

        ITypeMemberAnalyzer currentTypeMember = this.typeMemberAnalyzer;
        while (currentTypeMember != null) {
            String fullName = currentTypeMember.getClass().getName();
            if (checkDic.containsKey(fullName)) {
                checkDic.put(fullName, checkDic.get(fullName) + 1);
            }
            currentTypeMember = currentTypeMember.getNext();
        }

        ITypeAnalyzer currentType = this.typeAnalyzer;
        while (currentType != null) {
            String fullName = currentType.getClass().getName();
            if (checkDic.containsKey(fullName)) {
                checkDic.put(fullName, checkDic.get(fullName) + 1);
            }
            currentType = currentType.getNext();
        }

        IComplementConfigurator currentComplement = this.complementConfigurator;
        while (currentComplement != null) {
            String fullName = currentComplement.getClass().getName();
            if (checkDic.containsKey(fullName)) {
                checkDic.put(fullName, checkDic.get(fullName) + 1);
            }
            currentComplement = currentComplement.getNext();
        }
        //重复注册则抛出异常
        for (String key : checkDic.keySet()) {
            if (checkDic.get(key) > 1)
                throw new IllegalArgumentException("不能在管道中多次注册" + key);
        }
    }

    /**
     * 创建代理类型的构造器
     *
     * @param proxyType   代理类型
     * @param constructor 原构造器
     * @return 代理类型的构造器
     */
    private IInstanceConstructor createConstructor(Class<?> proxyType, IInstanceConstructor constructor) {

        //用原有的类型参数查找构造信息
        List<Parameter> paraObjs = constructor.getParameters();
        //构造信息
        Constructor<?> ctorInfo;
        try {
            //构造信息
            ctorInfo = (paraObjs == null || paraObjs.size() == 0)
                    ? proxyType.getDeclaredConstructor()
                    : proxyType.getDeclaredConstructor(paraObjs.stream().map(Parameter::getType).toArray(Class<?>[]::new));

            //找到了 构造新的代理类型的构造器
            ReflectionConstructor ctorObj = new ReflectionConstructor(ctorInfo);
            if (paraObjs != null) {
                //设置参数
                for (Parameter p : paraObjs) {
                    ctorObj.setParameter(p.getName(), p.getElementName(), p.getValueConverter(), p.getExpression());
                }
            }

            return ctorObj;

        } catch (NoSuchMethodException ex) {
            //找不到 构造器可能是自定义的 此时继续使用其原有的构造器
            return constructor;
        }
    }

    /**
     * 创建新对象构造器
     *
     * @param proxyType   代理类型
     * @param constructor 构造器
     * @return 新对象构造器
     */
    private IInstanceConstructor createNewInstanceConstructor(Class<?> proxyType, IInstanceConstructor constructor) {
        //参数
        Class<?>[] paraObjs = ((InstanceConstructor) constructor).getParameterTypes().toArray(new Class<?>[0]);
        try {
            //构造信息
            Constructor<?> ctorInfo = paraObjs.length == 0
                    ? proxyType.getDeclaredConstructor()
                    : proxyType.getDeclaredConstructor(paraObjs);

            //构造器
            return new ReflectionConstructor(ctorInfo);
        } catch (NoSuchMethodException ex) {
            //找不到 构造器可能是自定义的 此时继续使用其原有的构造器
            return constructor;
        }
    }

    /**
     * 调用管道判断是否需要创建代理对象
     *
     * @param generator    代理创建器
     * @param objType      当前的对象类型
     * @param configurator 对象类型配置器
     * @return 是否需要创建代理对象
     */
    private boolean shouldCreateProxyType(IProxyTypeGenerator generator, ObjectType objType, IObjectTypeConfigurator configurator) {
        boolean should = false;

        //后续管道的判定
        IProxyTypeGenerator pipeLine = generator;
        while (pipeLine != null) {
            should |= pipeLine.should(objType, configurator);
            pipeLine = pipeLine.getNext();
        }

        return should;
    }

    /**
     * 检查外键保证机制是否正确执行
     * 如果因为之前注册过此代理类型 此时进行增补
     *
     * @param objType 对象类型
     */
    private void checkForeignKeyGuarantee(ObjectType objType) {
        //获取定义的外键
        List<Attribute> attrs = Utils.getDefinedForeignAttributes(objType, null, new ObjectReferencePack<>());

        //检查构造的新属性
        if (attrs.size() > 0) {
            for (Attribute attribute : attrs) {
                Field field;
                try {
                    field = objType.getRebuildingType().getField(attribute.getName());
                } catch (NoSuchFieldException e) {
                    throw new RuntimeException("无法定义外键," + attribute.getName() + "字段未定义", e);
                }
                //构造FieldValueGetter
                FieldValueGetter valueGetter = new FieldValueGetter(field);
                attribute.setValueGetter(valueGetter);
                //构造FieldValueSetter
                ValueSetter setter = ValueSetter.create(field);
                attribute.setValueSetter(setter);

                objType.addAttribute(attribute);
            }
        }
    }

    /**
     * 从模型查找类型配置项。如果未找到返回null。
     *
     * @param structuralType 目标类型的对象系统类型
     * @return 配置项
     */
    public StructuralTypeConfiguration<?> findConfiguration(Class<?> structuralType) {
        return this.getTypeConfigs().getOrDefault(structuralType, null);
    }

    /**
     * 从模型查找隐式关联配置项建造器，返回第一个关联端标签与endsTag相同的建造器，如果未找到返回null。
     *
     * @param endsTag 关联端标签
     * @return 配置项建造器
     */
    public AssociationConfiguratorBuilder findImplicitAssociationConfigurationBuilder(String endsTag) {
        return this.associationConfiguratorBuilders.stream().filter(p -> p.generateEndsTag().equals(endsTag)).findFirst().orElse(null);
    }

    /**
     * 从模型查找序列化实体型配置项，如果未找到返回false。
     * 先查找与type完全相同的配置项；未找到时，如果已配置的某个序列化类型是type的子类型（即type是其基类或接口），也视为存在。
     *
     * @param type 类型
     * @return 是否存在
     */
    public boolean existSerializationEntityConfiguration(Class<?> type) {
        //查找类型直接存在的配置项
        boolean result = this.getSerializationTypes().containsKey(type);
        //没有直接存在的配置项 则查找是否有配置项的类型是type的基类或接口
        if (!result) {
            for (Class<?> sType : this.getSerializationTypes().keySet()) {
                //如果type是配置项的类型的基类或接口 则认为找到了
                if (type.isAssignableFrom(sType)) {
                    result = true;
                    break;
                }
            }
        }
        return result;
    }

    /**
     * 设置模型是否进行完整性检查（默认true）
     * 开启后建模时会先检查序列化模型，再检查对象数据模型，出现错误则抛出IntegrityCheckFailException
     *
     * @param integrityCheck 是否进行完整性检查
     */
    public void hasIntegrityCheck(boolean integrityCheck) {
        this.integrityCheck = integrityCheck;
    }

    /**
     * 为模型设置默认的存储标记
     * 建模时，尚未配置HeterogStorageExtension类型扩展的类型会被补上默认存储标记；只要存在这样的类型，模型的存储标记也会被一并设置
     *
     * @param defaultStorageSymbol 默认的存储标记
     * @return 自身
     */
    public ModelBuilder hasDefaultStorageSymbol(StorageSymbol defaultStorageSymbol) {
        this.defaultStorageSymbol = defaultStorageSymbol;
        return this;
    }

    /**
     * 启动一个关联型配置项，如果要启动的关联型配置项未创建则新建一个。
     *
     * @param assocType 要配置的关联的类型
     * @return 关联型配置项
     */
    public IAssociationTypeConfigurator associationI(Class<?> assocType) {
        return this.association(assocType);
    }

    /**
     * 启动一个复杂类型配置项，如果要启动的复杂类型配置项未创建则新建一个
     *
     * @param complexType 要配置的复杂类型
     * @return 复杂类型配置项
     */
    public IStructuralTypeConfigurator complexI(Class<?> complexType) {
        return this.complex(complexType);
    }

    /**
     * 启动一个实体型配置项，如果要启动的实体型配置项未创建则新建一个。
     *
     * @param entityType 要配置的实体类型
     * @return 实体型配置项
     */
    public IEntityTypeConfigurator entityI(Class<?> entityType) {
        return this.entity(entityType);
    }

    /**
     * 从指定的程序集名称中提取类型并注册到模型（参数为程序集名称或包含类型的包名，由解析器决定其含义）
     *
     * @param assembly 类型所在的程序集
     * @param analyzer 程序集解析器，负责从程序集中发现类型
     */
    public void registerType(String assembly, IAssemblyAnalyzer analyzer) {
        analyzer.analyze(assembly, this);
    }

    /**
     * 从指定的程序集名称中提取类型并注册到模型。
     * 使用默认的程序集解析器（DefaultAssemblyAnalyzer）按推断约定发现类型，建模器中已忽略的类型不会被注册。
     *
     * @param assembly 类型所在的程序集
     */
    public void registerType(String assembly) {
        DefaultAssemblyAnalyzer analyzer = new DefaultAssemblyAnalyzer(this.ignoredTypes);
        analyzer.analyze(assembly, this);
    }

    /**
     * 从指定的类型集合中提取类型并注册到模型。
     * 使用默认的程序集解析器（DefaultAssemblyAnalyzer）按推断约定处理这些类型，建模器中已忽略的类型不会被注册。
     *
     * @param types 类型集合
     */
    public void registerType(Class<?>... types) {
        DefaultAssemblyAnalyzer analyzer = new DefaultAssemblyAnalyzer(this.ignoredTypes);
        analyzer.analyze(types, this);
    }

    /**
     * 使用指定的程序集解析器从类型集合中提取类型并注册到模型
     *
     * @param analyzer 程序集解析器，负责从程序集中发现类型
     * @param types    类型集合
     */
    public void registerType(IAssemblyAnalyzer analyzer, Class<?>... types) {
        analyzer.analyze(types, this);
    }

    /**
     * 向类型成员解析管道注册中间件，该管道用于在反射建模过程中解析类型成员。
     *
     * @param middlewareDelegate 中间件委托
     * @return 类型成员解析管道建造器
     */
    public TypeMemberAnalyticPipelineBuilder useMemberAnalyzer(FunctionWithOneArg<ITypeMemberAnalyzer, ITypeMemberAnalyzer> middlewareDelegate) {
        return this.typeMemberAnalyticPipelineBuilder.use(middlewareDelegate);
    }

    /**
     * 向代理类型生成管道注册中间件，该管道用于为模型中注册的类型生成代理类。
     *
     * @param middlewareDelegate 中间件委托
     * @return 代理类型生成管道建造器
     */
    public ProxyTypeGenerationPipelineBuilder useProxyTypeGenerator(FunctionWithOneArg<IProxyTypeGenerator, IProxyTypeGenerator> middlewareDelegate) {
        return this.proxyTypeGenerationPipelineBuilder.use(middlewareDelegate);
    }

    /**
     * 向类型解析管道注册中间件，该管道用于在反射建模过程中解析类型
     *
     * @param middlewareDelegate 中间件委托
     * @return 类型解析管道建造器
     */
    public TypeAnalyticPipelineBuilder useTypeAnalyzer(FunctionWithOneArg<ITypeAnalyzer, ITypeAnalyzer> middlewareDelegate) {
        return this.typeAnalyticPipelineBuilder.use(middlewareDelegate);
    }

    /**
     * 向补充配置管道注册中间件，该管道用于在生成模型过程中执行补充配置。
     *
     * @param middlewareDelegate 中间件委托
     * @return 补充配置管道建造器
     */
    public ComplementConfigurationPipelineBuilder useComplementConfigurator(FunctionWithOneArg<IComplementConfigurator, IComplementConfigurator> middlewareDelegate) {
        if (this.complementConfigurationPipelineBuilder == null)
            this.complementConfigurationPipelineBuilder = new ComplementConfigurationPipelineBuilder();
        return this.complementConfigurationPipelineBuilder.use(middlewareDelegate);
    }

    /**
     * 向建模器添加类型配置项，以配置项的类型（getClrType()）为键存入类型配置项集合，已存在同键配置项时直接替换。
     *
     * @param configuration 类型配置项
     */
    public void addConfiguration(StructuralTypeConfiguration<?> configuration) {
        this.getTypeConfigs().put(configuration.getClrType(), configuration);
    }

    /**
     * 指定从程序集解析类型过程中应忽略的类型；如果该类型已创建配置项，则立即删除该配置项（模型构建时也会再次剔除）。
     *
     * @param ignored 要忽略的类型
     * @return 自身
     */
    public ModelBuilder ignore(Class<?> ignored) {
        //加入忽略
        this.ignoredTypes.add(ignored);
        //删除已有
        this.getTypeConfigs().remove(ignored);
        return this;
    }

    /**
     * 为建模设置类加载器
     * 在SpringBoot等框架中 存在多个类加载 此时需要将Obase的类加载器设置为主加载器而不是依赖加载器
     * 通常情况下 建模器在构造时（上下文不为null）会自动将上下文类型的类加载器设置为Obase的类加载器 如果需要更改 使用此方法在注册模型时修改
     * 注意：本方法设置的是全局类加载器缓存，会影响此后所有建模过程
     *
     * @param classLoader 类加载器
     */
    public void hasClassLoader(ClassLoader classLoader) {
        GlobalClassLoaderCache.getInstance().setClassLoader(classLoader);
    }
}
