package com.productwarehouse.identity.seed;

import com.productwarehouse.common.model.PlatformType;
import com.productwarehouse.config.AppProperties;
import com.productwarehouse.distribution.entity.ProductDistribution;
import com.productwarehouse.distribution.repository.ProductDistributionRepository;
import com.productwarehouse.identity.entity.DataScopeType;
import com.productwarehouse.identity.entity.SysPermission;
import com.productwarehouse.identity.entity.SysRole;
import com.productwarehouse.identity.entity.SysUser;
import com.productwarehouse.identity.entity.UserStatus;
import com.productwarehouse.identity.repository.SysPermissionRepository;
import com.productwarehouse.identity.repository.SysRoleRepository;
import com.productwarehouse.identity.repository.SysUserRepository;
import com.productwarehouse.organization.entity.SysOrg;
import com.productwarehouse.organization.repository.SysOrgRepository;
import com.productwarehouse.product.entity.Product;
import com.productwarehouse.product.entity.ProductSku;
import com.productwarehouse.product.model.PlatformSpecGroup;
import com.productwarehouse.product.entity.ProductStatus;
import com.productwarehouse.product.repository.ProductRepository;
import com.productwarehouse.shop.entity.Shop;
import com.productwarehouse.shop.entity.ShopStatus;
import com.productwarehouse.shop.repository.ShopRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Development / demonstration seed data. Runs only when the user table is empty and
 * {@code app.seed-demo=true}. Never used to store real platform credentials.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class DemoDataInitializer implements ApplicationRunner {

    public static final String DEMO_PASSWORD = "Admin@123456";
    public static final String ADMIN_PASSWORD = "123456";

    private final AppProperties appProperties;
    private final SysPermissionRepository permissionRepository;
    private final SysRoleRepository roleRepository;
    private final SysOrgRepository orgRepository;
    private final SysUserRepository userRepository;
    private final ShopRepository shopRepository;
    private final ProductRepository productRepository;
    private final ProductDistributionRepository distributionRepository;
    private final PasswordEncoder passwordEncoder;
    private final JdbcTemplate jdbcTemplate;

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (appProperties.getNetwork().isEnabled()) {
            // PW-LAN is a real identity network: local demo accounts must never be silently created.
            log.info("PW-LAN network mode is enabled; demo seed skipped.");
            return;
        }
        if (!appProperties.isSeedDemo()) {
            log.info("Demo seed disabled (app.seed-demo=false).");
            return;
        }
        if (userRepository.count() > 0) {
            if (appProperties.isSeedDemoTeam()) {
                log.info("Users already exist, skipping legacy team demo seed.");
                return;
            }
            consolidateLegacyDemoAccounts();
            return;
        }
        if (appProperties.isSeedDemoTeam()) {
            seedLegacyTeamDemo();
        } else {
            seedSingleAdmin();
        }
    }

    private void seedSingleAdmin() {
        log.info("Seeding single-admin base data ...");
        SysOrg root = saveOrg(null, "总部", 1);
        Map<String, SysPermission> permissions = seedPermissions();
        Map<String, SysRole> roles = seedRoles(permissions);
        saveUser("admin", "系统管理员", root.getId(), passwordEncoder.encode(ADMIN_PASSWORD),
                roles.get("ADMIN"), null);
        log.info("Single-admin seed finished. Only account: admin (initial password in the user guide).");
    }

    /**
     * Upgrades an existing default v0.19/v0.20 database to the v0.21 single-admin baseline.
     * Runs only while the non-admin accounts are exactly the five known seeded demo accounts,
     * so accounts created later by the operator are never removed on restart.
     */
    private void consolidateLegacyDemoAccounts() {
        List<SysUser> all = userRepository.findAllByOrderByIdAsc();
        SysUser admin = all.stream().filter(user -> "admin".equals(user.getUsername())).findFirst().orElse(null);
        List<SysUser> legacy = all.stream().filter(user -> !"admin".equals(user.getUsername())).toList();
        Set<String> actual = new LinkedHashSet<>(legacy.stream().map(SysUser::getUsername).toList());
        Set<String> expected = new LinkedHashSet<>(List.of("supervisor", "leader", "leader2", "member", "member2"));
        if (admin == null || !actual.equals(expected)) {
            log.info("Existing users are not the legacy six-account demo fixture; no account cleanup applied.");
            return;
        }
        Long adminId = admin.getId();
        Long adminOrgId = admin.getOrgId();
        for (SysUser user : legacy) {
            Long id = user.getId();
            jdbcTemplate.update("update product set owner_id = ?, org_id = ? where owner_id = ?", adminId, adminOrgId, id);
            jdbcTemplate.update("update shop set owner_id = ?, org_id = ? where owner_id = ?", adminId, adminOrgId, id);
            jdbcTemplate.update("update publish_task set owner_id = ?, org_id = ? where owner_id = ?", adminId, adminOrgId, id);
            jdbcTemplate.update("update sys_user set parent_id = ? where parent_id = ?", adminId, id);
            jdbcTemplate.update("delete from product_distribution where from_user_id = ? or to_user_id = ?", id, id);
            jdbcTemplate.update("delete from shop_distribution where from_user_id = ? or to_user_id = ?", id, id);
        }
        for (SysUser user : legacy) {
            jdbcTemplate.update("delete from sys_user where id = ?", user.getId());
        }
        admin.setPasswordHash(passwordEncoder.encode(ADMIN_PASSWORD));
        admin.setStatus(UserStatus.ACTIVE);
        userRepository.saveAndFlush(admin);
        log.info("Consolidated {} legacy demo accounts into admin: products/shops/tasks reassigned, distributions removed, admin password reset to the documented initial password.",
                legacy.size());
    }

    private void seedLegacyTeamDemo() {
        log.info("Seeding legacy six-account demo fixture (test profile only by default) ...");

        SysOrg root = saveOrg(null, "总部", 1);
        SysOrg dept = saveOrg(root.getId(), "电商事业部", 1);
        SysOrg group1 = saveOrg(dept.getId(), "店铺一组", 1);
        SysOrg group2 = saveOrg(dept.getId(), "店铺二组", 2);

        Map<String, SysPermission> permissions = seedPermissions();
        Map<String, SysRole> roles = seedRoles(permissions);

        String passwordHash = passwordEncoder.encode(DEMO_PASSWORD);
        SysUser admin = saveUser("admin", "系统管理员", root.getId(), passwordHash, roles.get("ADMIN"), null);
        SysUser supervisor = saveUser("supervisor", "运营主管", dept.getId(), passwordHash, roles.get("SUPERVISOR"), admin);
        SysUser leader = saveUser("leader", "一组组长", group1.getId(), passwordHash, roles.get("TEAM_LEAD"), supervisor);
        SysUser leader2 = saveUser("leader2", "二组组长", group2.getId(), passwordHash, roles.get("TEAM_LEAD"), supervisor);
        SysUser member = saveUser("member", "一组组员", group1.getId(), passwordHash, roles.get("MEMBER"), leader);
        SysUser member2 = saveUser("member2", "二组组员", group2.getId(), passwordHash, roles.get("MEMBER"), leader2);

        saveShop("抖店·一组旗舰店", PlatformType.DOUYIN, "DY-TEST-001", ShopStatus.ACTIVE,
                "演示店铺：抖音小店", leader, group1);
        saveShop("齐步供应链", PlatformType.WECHAT, "WX-TEST-001", ShopStatus.ACTIVE,
                "演示店铺：微信小店", leader, group1);
        saveShop("快手小店·二组好物", PlatformType.KUAISHOU, "KS-TEST-001", ShopStatus.ACTIVE,
                "演示店铺：快手小店", member2, group2);
        saveShop("抖店·一组组员店", PlatformType.DOUYIN, "DY-TEST-002", ShopStatus.ACTIVE,
                "演示店铺：组员自己的抖音小店", member, group1);

        Product hoodie = seedProducts(leader, group1, member, member2, group2);
        ProductDistribution distribution = new ProductDistribution();
        distribution.setProductId(hoodie.getId());
        distribution.setFromUserId(leader.getId());
        distribution.setToUserId(member.getId());
        distribution.setNote("演示：上级下发");
        distributionRepository.save(distribution);
        log.info("Demo seed finished. Demo accounts: admin / supervisor / leader / leader2 / member / member2, password: {}",
                DEMO_PASSWORD);
    }

    private SysOrg saveOrg(Long parentId, String name, int sortOrder) {
        SysOrg org = new SysOrg(parentId, name, sortOrder);
        org.setPath("/");
        SysOrg saved = orgRepository.saveAndFlush(org);
        String parentPath = parentId == null ? "/" : orgRepository.findById(parentId)
                .map(SysOrg::getPath).orElse("/");
        saved.setPath(parentPath + saved.getId() + "/");
        return orgRepository.saveAndFlush(saved);
    }

    private Map<String, SysPermission> seedPermissions() {
        List<SysPermission> list = List.of(
                new SysPermission("dashboard:view", "查看概览看板", "dashboard"),
                new SysPermission("product:read", "查看商品", "product"),
                new SysPermission("product:write", "创建/编辑商品", "product"),
                new SysPermission("product:publish", "发布/下架商品", "product"),
                new SysPermission("product:delete", "删除商品", "product"),
                new SysPermission("product:distribute", "下发商品给下辖成员", "product"),
                new SysPermission("shop:read", "查看店铺", "shop"),
                new SysPermission("shop:write", "管理店铺", "shop"),
                new SysPermission("shop:distribute", "下发店铺给下辖成员", "shop"),
                new SysPermission("task:read", "查看任务", "task"),
                new SysPermission("task:retry", "重试任务", "task"),
                new SysPermission("user:read", "查看用户", "identity"),
                new SysPermission("user:create", "添加下级账号", "identity"),
                new SysPermission("user:manage", "启用或停用下辖账号", "identity"),
                new SysPermission("org:read", "查看组织", "organization"));
        Map<String, SysPermission> result = new LinkedHashMap<>();
        for (SysPermission permission : list) {
            result.put(permission.getCode(), permissionRepository.save(permission));
        }
        return result;
    }

    private Map<String, SysRole> seedRoles(Map<String, SysPermission> permissions) {
        SysRole admin = saveRole("ADMIN", "系统管理员", DataScopeType.ALL, "拥有全部权限，数据范围为全部",
                permissions.values());
        SysRole supervisor = saveRole("SUPERVISOR", "主管", DataScopeType.TEAM_SUBTREE, "管理本人及下辖汇报链的数据，可添加组长",
                pick(permissions, "dashboard:view", "product:read", "product:write", "product:delete",
                        "product:publish", "product:distribute", "shop:read", "shop:write", "shop:distribute",
                        "task:read", "task:retry",
                        "org:read", "user:read", "user:create", "user:manage"));
        SysRole teamLead = saveRole("TEAM_LEAD", "组长", DataScopeType.TEAM_SUBTREE, "管理本人及下辖组员的数据，可添加组员",
                pick(permissions, "dashboard:view", "product:read", "product:write", "product:publish",
                        "product:distribute", "shop:read", "task:read", "task:retry", "org:read",
                        "shop:distribute",
                        "user:read", "user:create", "user:manage"));
        SysRole member = saveRole("MEMBER", "组员", DataScopeType.SELF, "只能查看和操作自己的、以及上级下发的商品",
                pick(permissions, "dashboard:view", "product:read", "product:write", "product:publish",
                        "shop:read", "task:read"));
        Map<String, SysRole> result = new LinkedHashMap<>();
        result.put("ADMIN", admin);
        result.put("SUPERVISOR", supervisor);
        result.put("TEAM_LEAD", teamLead);
        result.put("MEMBER", member);
        return result;
    }

    private SysRole saveRole(String code, String name, DataScopeType scope, String description,
                             java.util.Collection<SysPermission> permissions) {
        SysRole role = new SysRole();
        role.setCode(code);
        role.setName(name);
        role.setDataScope(scope);
        role.setDescription(description);
        role.setPermissions(new LinkedHashSet<>(permissions));
        return roleRepository.save(role);
    }

    private List<SysPermission> pick(Map<String, SysPermission> permissions, String... codes) {
        return Arrays.stream(codes).map(permissions::get).toList();
    }

    private SysUser saveUser(String username, String displayName, Long orgId, String passwordHash, SysRole role,
                             SysUser parent) {
        SysUser user = new SysUser();
        user.setUsername(username);
        user.setDisplayName(displayName);
        user.setOrgId(orgId);
        user.setPasswordHash(passwordHash);
        user.setStatus(UserStatus.ACTIVE);
        user.setParentId(parent == null ? null : parent.getId());
        user.setRoles(new LinkedHashSet<>(Set.of(role)));
        return userRepository.save(user);
    }

    private void saveShop(String name, PlatformType platform, String platformShopId, ShopStatus status,
                          String remark, SysUser owner, SysOrg org) {
        Shop shop = new Shop();
        shop.setName(name);
        shop.setPlatform(platform);
        shop.setPlatformShopId(platformShopId);
        shop.setStatus(status);
        shop.setRemark(remark);
        shop.setOwnerId(owner.getId());
        shop.setOrgId(org.getId());
        shopRepository.save(shop);
    }

    private Product seedProducts(SysUser leader, SysOrg group1, SysUser member, SysUser member2, SysOrg group2) {
        Product hoodie = newProduct("P-DEMO-0001", "秋季加绒卫衣", "秋冬新款 · 舒适加绒", "服饰", "示例品牌",
                "加绒连帽卫衣，适合秋冬日常穿着。演示数据，可自由修改。", ProductStatus.READY, leader, group1);
        hoodie.setAttributes(attrs("材质", "棉混纺", "厚薄", "加绒"));
        hoodie.setMainImageUrl("/api/media/demo/hoodie/main");
        hoodie.setImages(new ArrayList<>(List.of("/api/media/demo/hoodie/1", "/api/media/demo/hoodie/2")));
        hoodie.setPromoVideoUrl("/api/media/demo/video");
        hoodie.setListingTitle("秋冬加绒连帽卫衣 男女同款");
        hoodie.setListingQuantity(200);
        hoodie.setStockCode("JS-DEMO-0001");
        Map<String, List<PlatformSpecGroup>> hoodieSpecs = new LinkedHashMap<>();
        hoodieSpecs.put("DOUYIN", List.of(
                new PlatformSpecGroup("颜色分类", List.of("黑色", "灰色")),
                new PlatformSpecGroup("尺码", List.of("L", "XL"))));
        hoodieSpecs.put("WECHAT", List.of(
                new PlatformSpecGroup("颜色", List.of("黑色", "灰色")),
                new PlatformSpecGroup("尺码", List.of("L", "XL"))));
        hoodieSpecs.put("KUAISHOU", List.of(
                new PlatformSpecGroup("颜色", List.of("黑色", "灰色")),
                new PlatformSpecGroup("规格", List.of("L", "XL"))));
        hoodie.setPlatformSpecs(hoodieSpecs);
        hoodie.getSkus().add(newSku(hoodie, "SKU-HOODIE-BLK-L", "黑色 / L", "159.00", 120,
                attrs("颜色", "黑色", "尺码", "L")));
        hoodie.getSkus().add(newSku(hoodie, "SKU-HOODIE-GRY-XL", "灰色 / XL", "169.00", 80,
                attrs("颜色", "灰色", "尺码", "XL")));
        productRepository.saveAndFlush(hoodie);

        Product cup = newProduct("P-DEMO-0002", "便携保温杯 500ml", "316 不锈钢 · 长效保温", "家居日用", "示例品牌",
                "轻量便携保温杯，500ml 容量。演示数据，可自由修改。", ProductStatus.READY, member, group1);
        cup.setAttributes(attrs("容量", "500ml", "材质", "316 不锈钢"));
        cup.setMainImageUrl("/api/media/demo/cup/main");
        cup.setImages(new ArrayList<>(List.of("/api/media/demo/cup/1", "/api/media/demo/cup/2")));
        cup.setPromoVideoUrl("/api/media/demo/video");
        cup.setListingTitle("316不锈钢便携保温杯 500ml");
        cup.setListingQuantity(300);
        cup.setStockCode("JS-DEMO-0002");
        Map<String, List<PlatformSpecGroup>> cupSpecs = new LinkedHashMap<>();
        cupSpecs.put("DOUYIN", List.of(new PlatformSpecGroup("颜色", List.of("奶油白", "雾霾蓝"))));
        cupSpecs.put("WECHAT", List.of(new PlatformSpecGroup("颜色", List.of("奶油白", "雾霾蓝")), new PlatformSpecGroup("容量", List.of("500ml"))));
        cupSpecs.put("KUAISHOU", List.of(new PlatformSpecGroup("颜色", List.of("奶油白", "雾霾蓝"))));
        cup.setPlatformSpecs(cupSpecs);
        cup.getSkus().add(newSku(cup, "SKU-CUP-500", "奶油白 500ml", "79.00", 200,
                attrs("颜色", "奶油白", "容量", "500ml")));
        productRepository.saveAndFlush(cup);

        Product warmer = newProduct("P-DEMO-0003", "桌面暖手宝", "小巧速热 · 三档调温", "数码配件", "示例品牌",
                "桌面迷你暖手宝，三档温度可调。演示数据，可自由修改。", ProductStatus.DRAFT, member2, group2);
        warmer.setAttributes(attrs("功率", "15W", "档位", "三档"));
        warmer.setMainImageUrl("/api/media/demo/warmer/main");
        warmer.setImages(new ArrayList<>(List.of("/api/media/demo/warmer/1", "/api/media/demo/warmer/2")));
        warmer.setListingQuantity(120);
        warmer.setListingTitle("迷你桌面暖手宝 三档速热");
        warmer.setStockCode("JS-DEMO-0003");
        Map<String, List<PlatformSpecGroup>> warmerSpecs = new LinkedHashMap<>();
        warmerSpecs.put("DOUYIN", List.of(new PlatformSpecGroup("颜色", List.of("暖白", "燕麦色"))));
        warmer.setPlatformSpecs(warmerSpecs);
        warmer.getSkus().add(newSku(warmer, "SKU-WARMER-01", "标准版", "69.00", 50,
                attrs("颜色", "暖白", "版本", "标准版")));
        productRepository.saveAndFlush(warmer);
        return hoodie;
    }

    private Product newProduct(String productNo, String title, String subtitle, String categoryName, String brand,
                               String description, ProductStatus status, SysUser owner, SysOrg org) {
        Product product = new Product();
        product.setProductNo(productNo);
        product.setTitle(title);
        product.setListingTitle(title);
        product.setListingQuantity(100);
        product.setPlatformSpecs(new LinkedHashMap<>());
        product.setSubtitle(subtitle);
        product.setCategoryName(categoryName);
        product.setBrand(brand);
        product.setDescription(description);
        product.setStatus(status);
        product.setOwnerId(owner.getId());
        product.setOrgId(org.getId());
        product.setImages(new ArrayList<>());
        product.setAttributes(new LinkedHashMap<>());
        return product;
    }

    private ProductSku newSku(Product product, String skuCode, String name, String price, int stock,
                              Map<String, Object> attributes) {
        ProductSku sku = new ProductSku();
        sku.setProduct(product);
        sku.setSkuCode(skuCode);
        sku.setName(name);
        sku.setPrice(new BigDecimal(price));
        sku.setStock(stock);
        sku.setAttributes(attributes);
        return sku;
    }

    private static Map<String, Object> attrs(Object... keyValues) {
        Map<String, Object> map = new LinkedHashMap<>();
        for (int i = 0; i + 1 < keyValues.length; i += 2) {
            map.put(String.valueOf(keyValues[i]), keyValues[i + 1]);
        }
        return map;
    }
}
