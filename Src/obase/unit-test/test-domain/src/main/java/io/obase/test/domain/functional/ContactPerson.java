package io.obase.test.domain.functional;

/**
 * 联系人 含一个引用类型的复杂属性
 */
public class ContactPerson {

    /**
     * 唯一标识
     */
    private int id;

    /**
     * 姓名
     */
    private String name;

    /**
     * 联系方式 复杂属性
     */
    private ContactDetail contact;

    /**
     * 获取唯一标识
     *
     * @return 唯一标识
     */
    public int getId() {
        return this.id;
    }

    /**
     * 设置唯一标识
     *
     * @param id 唯一标识
     */
    public void setId(int id) {
        this.id = id;
    }

    /**
     * 获取姓名
     *
     * @return 姓名
     */
    public String getName() {
        return this.name;
    }

    /**
     * 设置姓名
     *
     * @param name 姓名
     */
    public void setName(String name) {
        this.name = name;
    }

    /**
     * 获取联系方式
     *
     * @return 联系方式
     */
    public ContactDetail getContact() {
        return this.contact;
    }

    /**
     * 设置联系方式
     *
     * @param contact 联系方式
     */
    public void setContact(ContactDetail contact) {
        this.contact = contact;
    }
}
