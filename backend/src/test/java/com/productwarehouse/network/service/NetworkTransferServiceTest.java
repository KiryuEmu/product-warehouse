package com.productwarehouse.network.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.productwarehouse.common.exception.BusinessException;
import com.productwarehouse.common.model.PlatformType;
import com.productwarehouse.config.AppProperties;
import com.productwarehouse.distribution.repository.ShopDistributionRepository;
import com.productwarehouse.identity.api.UserSummaryResponse;
import com.productwarehouse.identity.service.DirectoryService;
import com.productwarehouse.identity.service.UserService;
import com.productwarehouse.media.service.MediaStorageService;
import com.productwarehouse.network.agent.AgentControlClient;
import com.productwarehouse.network.api.NetworkDtos.MemberTransferRequest;
import com.productwarehouse.network.api.NetworkDtos.OutgoingView;
import com.productwarehouse.network.api.NetworkDtos.PackageImportResult;
import com.productwarehouse.network.api.NetworkDtos.ShopTransferRequest;
import com.productwarehouse.network.api.NetworkDtos.TransferRequest;
import com.productwarehouse.network.entity.NetworkAccount;
import com.productwarehouse.network.entity.NetworkOutgoing;
import com.productwarehouse.network.entity.NetworkSharedMember;
import com.productwarehouse.network.entity.NetworkShopImport;
import com.productwarehouse.network.repository.NetworkAccountRepository;
import com.productwarehouse.network.repository.NetworkAuditRepository;
import com.productwarehouse.network.repository.NetworkImportRepository;
import com.productwarehouse.network.repository.NetworkOutgoingRepository;
import com.productwarehouse.network.repository.NetworkSharedMemberRepository;
import com.productwarehouse.network.repository.NetworkShopImportRepository;
import com.productwarehouse.product.entity.Product;
import com.productwarehouse.product.entity.ProductStatus;
import com.productwarehouse.product.repository.ProductRepository;
import com.productwarehouse.product.service.ProductService;
import com.productwarehouse.security.DataScope;
import com.productwarehouse.security.DataScopeService;
import com.productwarehouse.security.UserPrincipal;
import com.productwarehouse.shop.dto.ShopResponse;
import com.productwarehouse.shop.entity.Shop;
import com.productwarehouse.shop.entity.ShopStatus;
import com.productwarehouse.shop.repository.ShopRepository;
import com.productwarehouse.shop.service.ShopService;
import jakarta.validation.Validator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

import java.time.Instant;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Service-level contracts for the cross-device transfer paths that do not need a running
 * auth-agent: product archive guard, safe shop/member payloads, field-level import and
 * idempotency for the shop/member package kinds.
 */
@ExtendWith(MockitoExtension.class)
class NetworkTransferServiceTest {

    @Mock
    private AgentControlClient agent;
    @Mock
    private Validator validator;
    @Mock
    private MediaStorageService mediaStorage;
    @Mock
    private ProductService productService;
    @Mock
    private ProductRepository productRepository;
    @Mock
    private DataScopeService dataScopeService;
    @Mock
    private NetworkAccountRepository accountRepository;
    @Mock
    private NetworkOutgoingRepository outgoingRepository;
    @Mock
    private NetworkImportRepository importRepository;
    @Mock
    private NetworkAuditRepository auditRepository;
    @Mock
    private ShopService shopService;
    @Mock
    private ShopRepository shopRepository;
    @Mock
    private ShopDistributionRepository shopDistributionRepository;
    @Mock
    private UserService userService;
    @Mock
    private NetworkShopImportRepository shopImportRepository;
    @Mock
    private NetworkSharedMemberRepository sharedMemberRepository;
    @Mock
    private DirectoryService directoryService;

    private NetworkTransferService service;
    private UserPrincipal actor;
    private final ObjectMapper mapper = new ObjectMapper();

    @BeforeEach
    void setUp() throws Exception {
        AppProperties properties = new AppProperties();
        properties.getNetwork().setEnabled(true);
        service = new NetworkTransferService(properties, agent, mapper, validator, mediaStorage, productService,
                productRepository, dataScopeService, accountRepository, outgoingRepository, importRepository,
                auditRepository, shopService, shopRepository, shopDistributionRepository, userService,
                shopImportRepository, sharedMemberRepository, directoryService);
        actor = new UserPrincipal(1L, "admin", "管理员", 1L, "总部", "/1",
                Set.of("ADMIN"), Set.of("product:write", "shop:write", "user:read"), Set.of(), 0L);
        NetworkAccount account = new NetworkAccount();
        account.setNetworkUid("local-account-uid");
        account.setHandle("admin@localnode");
        lenient().when(accountRepository.findByLocalUserId(1L)).thenReturn(Optional.of(account));
        lenient().when(agent.status()).thenReturn(mapper.readTree(
                "{\"initialized\":true,\"nodeId\":\"local-node\",\"nodeCode\":\"LOC001\",\"nodeName\":\"本机\"}"));
        lenient().when(agent.nodes()).thenReturn(mapper.readTree(
                "[{\"nodeId\":\"target-node\",\"nodeCode\":\"TGT001\",\"nodeName\":\"目标设备\"}]"));
        lenient().when(dataScopeService.resolve(any())).thenReturn(new DataScope(true, Set.of()));
        lenient().when(outgoingRepository.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));
    }

    @Test
    void refusesToSendArchivedProductBeforeBuildingOrDispatchingManifest() {
        Product archived = new Product();
        archived.setId(5L);
        archived.setOwnerId(1L);
        archived.setOrgId(1L);
        archived.setTitle("秋季加绒卫衣");
        archived.setStatus(ProductStatus.ARCHIVED);
        when(productRepository.findById(5L)).thenReturn(Optional.of(archived));

        BusinessException error = assertThrows(BusinessException.class,
                () -> service.send(actor, new TransferRequest(List.of(5L), "target-node", "请查收")));

        assertEquals(HttpStatus.BAD_REQUEST, error.getStatus());
        assertTrue(error.getMessage().contains("已归档商品不可发送"));
        verify(agent, never()).sendTransfer(any());
        verify(outgoingRepository, never()).save(any());
    }

    @Test
    void sendShopsBuildsSecretFreeManifestAndRecordsOutgoing() throws Exception {
        Shop shop = new Shop();
        shop.setId(9L);
        shop.setName("抖音旗舰店");
        shop.setPlatform(PlatformType.DOUYIN);
        shop.setPlatformShopId("DY-001");
        shop.setStatus(ShopStatus.ACTIVE);
        shop.setRemark("售前售后");
        shop.setOwnerId(1L);
        shop.setOrgId(1L);
        when(shopRepository.findById(9L)).thenReturn(Optional.of(shop));
        when(directoryService.userDisplayNames()).thenReturn(Map.of(1L, "管理员"));
        when(directoryService.orgNames()).thenReturn(Map.of(1L, "总部"));
        when(agent.sendTransfer(any())).thenReturn(mapper.readTree("{\"manifestHash\":\"hash-1\"}"));

        OutgoingView view = service.sendShops(actor, new ShopTransferRequest(List.of(9L), "target-node", "请查收"));

        assertEquals("DELIVERED", view.status());
        assertEquals("SHOP", view.packageKind());
        assertEquals(1, view.productCount());
        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, Object>> captor = ArgumentCaptor.forClass(Map.class);
        verify(agent).sendTransfer(captor.capture());
        Map<String, Object> payload = captor.getValue();
        @SuppressWarnings("unchecked")
        Map<String, Object> manifest = (Map<String, Object>) payload.get("manifest");
        assertEquals("pw-shop-bundle", manifest.get("manifestFormat"));
        assertEquals("SHOP", manifest.get("packageKind"));
        assertTrue(((List<?>) payload.get("blobs")).isEmpty());
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> items = (List<Map<String, Object>>) manifest.get("items");
        assertEquals(1, items.size());
        Map<String, Object> item = items.get(0);
        assertEquals("抖音旗舰店", item.get("name"));
        assertEquals("DOUYIN", item.get("platform"));
        assertEquals("DY-001", item.get("platformShopId"));
        assertEquals("ACTIVE", item.get("status"));
        assertEquals("售前售后", item.get("remark"));
        for (String key : item.keySet()) {
            String lower = key.toLowerCase();
            assertFalse(lower.contains("token") || lower.contains("secret") || lower.contains("password")
                    || lower.contains("cookie") || lower.contains("credential"), key);
        }
        ArgumentCaptor<NetworkOutgoing> saved = ArgumentCaptor.forClass(NetworkOutgoing.class);
        verify(outgoingRepository, atLeastOnce()).saveAndFlush(saved.capture());
        assertEquals("SHOP", saved.getValue().getPackageKind());
        assertEquals("DELIVERED", saved.getValue().getStatus());
        verify(auditRepository).save(any());
    }

    @Test
    void sendShopsRejectsShopsOutsideActorDataScope() {
        Shop shop = new Shop();
        shop.setId(10L);
        shop.setName("别人的店铺");
        shop.setPlatform(PlatformType.WECHAT);
        shop.setOwnerId(77L);
        shop.setOrgId(88L);
        when(shopRepository.findById(10L)).thenReturn(Optional.of(shop));
        when(dataScopeService.resolve(any())).thenReturn(new DataScope(false, Set.of()));

        BusinessException error = assertThrows(BusinessException.class,
                () -> service.sendShops(actor, new ShopTransferRequest(List.of(10L), "target-node", "")));

        assertEquals(HttpStatus.FORBIDDEN, error.getStatus());
        verify(agent, never()).sendTransfer(any());
    }

    @Test
    void sendMembersSharesOnlySafeDirectoryFields() throws Exception {
        UserSummaryResponse boss = new UserSummaryResponse(1L, "admin", "管理员", 3L, "华东组", "ACTIVE",
                List.of("ADMIN"), null, null, Instant.now());
        UserSummaryResponse alice = new UserSummaryResponse(2L, "alice", "爱丽丝", 3L, "华东组", "ACTIVE",
                List.of("OPERATOR"), 1L, "管理员", Instant.now());
        when(userService.list(actor)).thenReturn(List.of(boss, alice));
        when(agent.sendTransfer(any())).thenReturn(mapper.readTree("{\"manifestHash\":\"hash-2\"}"));

        OutgoingView view = service.sendMembers(actor, new MemberTransferRequest(List.of(2L), "target-node", "名册"));

        assertEquals("MEMBER", view.packageKind());
        assertEquals("DELIVERED", view.status());
        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, Object>> captor = ArgumentCaptor.forClass(Map.class);
        verify(agent).sendTransfer(captor.capture());
        @SuppressWarnings("unchecked")
        Map<String, Object> manifest = (Map<String, Object>) captor.getValue().get("manifest");
        assertEquals("pw-member-bundle", manifest.get("manifestFormat"));
        assertEquals("MEMBER", manifest.get("packageKind"));
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> items = (List<Map<String, Object>>) manifest.get("items");
        assertEquals(1, items.size());
        Map<String, Object> item = items.get(0);
        assertEquals(Set.of("memberKey", "handle", "displayName", "role", "homeNodeCode", "homeNodeName",
                "orgName", "parentHandle", "status", "contentHash"), item.keySet());
        assertEquals("alice", item.get("handle"));
        assertEquals("爱丽丝", item.get("displayName"));
        assertEquals("OPERATOR", item.get("role"));
        assertEquals("LOC001", item.get("homeNodeCode"));
        assertEquals("本机", item.get("homeNodeName"));
        assertEquals("admin", item.get("parentHandle"));
    }

    @Test
    void sendMembersRefusesMembersOutsideVisibleDirectory() {
        when(userService.list(actor)).thenReturn(List.of());

        BusinessException error = assertThrows(BusinessException.class,
                () -> service.sendMembers(actor, new MemberTransferRequest(List.of(99L), "target-node", "")));

        assertEquals(HttpStatus.FORBIDDEN, error.getStatus());
        assertTrue(error.getMessage().contains("成员不存在或不在可发送范围内"));
        verify(agent, never()).sendTransfer(any());
    }

    @Test
    void sendMembersRequiresUserReadPermission() throws Exception {
        UserPrincipal clerk = new UserPrincipal(1L, "clerk", "职员", 1L, "总部", "/1",
                Set.of("CLERK"), Set.of("product:write"), Set.of(), 0L);

        BusinessException error = assertThrows(BusinessException.class,
                () -> service.sendMembers(clerk, new MemberTransferRequest(List.of(2L), "target-node", "")));

        assertEquals(HttpStatus.FORBIDDEN, error.getStatus());
        assertTrue(error.getMessage().contains("user:read"));
        verifyNoInteractions(userService);
    }

    @Test
    void importMemberPackageStoresReadOnlyCardsIdempotentlyWithoutProvisioning() throws Exception {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("memberKey", "member-key-1");
        item.put("handle", "alice");
        item.put("displayName", "爱丽丝");
        item.put("role", "OPERATOR");
        item.put("homeNodeCode", "REM001");
        item.put("homeNodeName", "远端设备");
        item.put("orgName", "华东组");
        item.put("parentHandle", "admin");
        item.put("status", "ACTIVE");
        item.put("contentHash", service.contentHashOf(item));
        when(agent.inbox()).thenReturn(mapper.valueToTree(List.of(packageOf("pw-member-bundle", "MEMBER",
                "transfer-1", item))));

        Map<String, NetworkSharedMember> store = new HashMap<>();
        when(sharedMemberRepository.findByTransferIdAndMemberKey(anyString(), anyString()))
                .thenAnswer(inv -> Optional.ofNullable(store.get(inv.getArgument(0) + "|" + inv.getArgument(1))));
        when(sharedMemberRepository.save(any())).thenAnswer(inv -> {
            NetworkSharedMember saved = inv.getArgument(0);
            store.put(saved.getTransferId() + "|" + saved.getMemberKey(), saved);
            return saved;
        });

        PackageImportResult first = service.importPackage(actor, "transfer-1");

        assertEquals("MEMBER", first.packageKind());
        assertEquals(List.of("member-key-1"), first.importedRefs());
        assertEquals(List.of("爱丽丝"), first.importedTitles());
        assertTrue(first.skipped().isEmpty());
        assertTrue(first.acknowledged());
        verify(agent).ackInbox("transfer-1");
        NetworkSharedMember saved = store.values().iterator().next();
        assertEquals("alice", saved.getHandle());
        assertEquals("OPERATOR", saved.getRole());
        assertEquals("REM001", saved.getHomeNodeCode());
        assertEquals("远端设备", saved.getOriginNodeName());
        assertEquals("bob@remote", saved.getSharedBy());
        assertEquals("admin@localnode", saved.getImportedBy());
        // No local account provisioning, role assignment or repository writes of any other kind.
        verifyNoInteractions(userService, productService, shopService);

        PackageImportResult second = service.importPackage(actor, "transfer-1");

        assertTrue(second.importedRefs().isEmpty());
        assertEquals(List.of("爱丽丝（此前已导入）"), second.skipped());
        verify(sharedMemberRepository, times(1)).save(any());
        verify(agent, times(2)).ackInbox("transfer-1");
    }

    @Test
    void importShopPackageCreatesNewLocalShopOnceAndSkipsDuplicateDelivery() throws Exception {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("shopKey", "shop-key-1");
        item.put("name", "抖音旗舰店");
        item.put("platform", "DOUYIN");
        item.put("platformShopId", "DY-001");
        item.put("status", "ACTIVE");
        item.put("remark", "售前售后");
        item.put("ownerDisplayName", "管理员");
        item.put("orgName", "总部");
        item.put("contentHash", service.contentHashOf(item));
        when(agent.inbox()).thenReturn(mapper.valueToTree(List.of(packageOf("pw-shop-bundle", "SHOP",
                "transfer-2", item))));
        when(shopRepository.findByPlatformAndPlatformShopId(any(), any())).thenReturn(Optional.empty());
        when(shopService.create(any(), any())).thenReturn(new ShopResponse(33L, "抖音旗舰店", PlatformType.DOUYIN,
                "DY-001", ShopStatus.ACTIVE, "售前售后", 1L, "管理员", 1L, "总部",
                Instant.now(), Instant.now(), 0L, true, false, null, null));

        Map<String, NetworkShopImport> store = new HashMap<>();
        when(shopImportRepository.findByTransferIdAndShopKey(anyString(), anyString()))
                .thenAnswer(inv -> Optional.ofNullable(store.get(inv.getArgument(0) + "|" + inv.getArgument(1))));
        when(shopImportRepository.save(any())).thenAnswer(inv -> {
            NetworkShopImport saved = inv.getArgument(0);
            store.put(saved.getTransferId() + "|" + saved.getShopKey(), saved);
            return saved;
        });

        PackageImportResult first = service.importPackage(actor, "transfer-2");

        assertEquals("SHOP", first.packageKind());
        assertEquals(List.of("shop-key-1"), first.importedRefs());
        assertEquals(List.of("抖音旗舰店"), first.importedTitles());
        assertTrue(first.acknowledged());
        verify(shopService, times(1)).create(any(), any());
        assertEquals(33L, store.values().iterator().next().getLocalShopId());
        verify(agent).ackInbox("transfer-2");

        PackageImportResult second = service.importPackage(actor, "transfer-2");

        assertTrue(second.importedRefs().isEmpty());
        assertEquals(List.of("抖音旗舰店（此前已导入）"), second.skipped());
        verify(shopService, times(1)).create(any(), any());
        verify(agent, times(2)).ackInbox("transfer-2");
    }

    @Test
    void importShopPackageRejectsTamperedItemWithoutCreatingOrAcknowledging() throws Exception {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("shopKey", "shop-key-2");
        item.put("name", "被篡改的店铺");
        item.put("platform", "DOUYIN");
        item.put("contentHash", "0".repeat(64));
        when(agent.inbox()).thenReturn(mapper.valueToTree(List.of(packageOf("pw-shop-bundle", "SHOP",
                "transfer-3", item))));

        BusinessException error = assertThrows(BusinessException.class,
                () -> service.importPackage(actor, "transfer-3"));

        assertEquals(HttpStatus.BAD_REQUEST, error.getStatus());
        assertTrue(error.getMessage().contains("内容哈希校验失败"));
        verify(shopService, never()).create(any(), any());
        verify(agent, never()).ackInbox(anyString());
    }

    @Test
    void importShopPackageRequiresShopWriteEvenForProductManagers() throws Exception {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("shopKey", "shop-key-3");
        item.put("name", "抖音旗舰店");
        item.put("platform", "DOUYIN");
        item.put("contentHash", "0".repeat(64));
        when(agent.inbox()).thenReturn(mapper.valueToTree(List.of(packageOf("pw-shop-bundle", "SHOP",
                "transfer-4", item))));
        UserPrincipal productOnly = new UserPrincipal(1L, "clerk", "职员", 1L, "总部", "/1",
                Set.of("CLERK"), Set.of("product:write"), Set.of(), 0L);

        BusinessException error = assertThrows(BusinessException.class,
                () -> service.importPackage(productOnly, "transfer-4"));

        assertEquals(HttpStatus.FORBIDDEN, error.getStatus());
        assertTrue(error.getMessage().contains("无权导入该类型的收件包"));
        verify(shopService, never()).create(any(), any());
        verify(agent, never()).ackInbox(anyString());
    }

    private Map<String, Object> packageOf(String format, String kind, String transferId, Map<String, Object> item) {
        Map<String, Object> manifest = new LinkedHashMap<>();
        manifest.put("manifestFormat", format);
        manifest.put("manifestVersion", 1);
        manifest.put("packageKind", kind);
        manifest.put("transferId", transferId);
        manifest.put("createdAt", System.currentTimeMillis());
        manifest.put("senderNodeId", "remote-node");
        manifest.put("senderNodeCode", "REM001");
        manifest.put("senderNodeName", "远端设备");
        manifest.put("senderHandle", "bob@remote");
        manifest.put("items", List.of(item));
        manifest.put("media", List.of());
        Map<String, Object> pkg = new LinkedHashMap<>();
        pkg.put("transferId", transferId);
        pkg.put("manifestHash", "manifest-hash");
        pkg.put("manifest", manifest);
        pkg.put("blobs", List.of());
        pkg.put("receivedAt", System.currentTimeMillis());
        return pkg;
    }
}
