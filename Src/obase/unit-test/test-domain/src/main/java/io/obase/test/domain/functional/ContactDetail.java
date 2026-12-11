package io.obase.test.domain.functional;

/**
 * 联系方式 作为复杂属性使用
 */
public class ContactDetail {

    /**
     * 街道
     */
    private String street;

    /**
     * 城市
     */
    private String city;

    /**
     * 邮政编码
     */
    private String postcode;

    /**
     * 获取街道
     *
     * @return 街道
     */
    public String getStreet() {
        return this.street;
    }

    /**
     * 设置街道
     *
     * @param street 街道
     */
    public void setStreet(String street) {
        this.street = street;
    }

    /**
     * 获取城市
     *
     * @return 城市
     */
    public String getCity() {
        return this.city;
    }

    /**
     * 设置城市
     *
     * @param city 城市
     */
    public void setCity(String city) {
        this.city = city;
    }

    /**
     * 获取邮政编码
     *
     * @return 邮政编码
     */
    public String getPostcode() {
        return this.postcode;
    }

    /**
     * 设置邮政编码
     *
     * @param postcode 邮政编码
     */
    public void setPostcode(String postcode) {
        this.postcode = postcode;
    }
}
