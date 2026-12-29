package com.productwarehouse.network.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.productwarehouse.common.exception.BusinessException;
import com.productwarehouse.config.AppProperties;
import com.productwarehouse.media.service.MediaStorageService;
import com.productwarehouse.network.agent.AgentControlClient;
import com.productwarehouse.network.api.NetworkDtos.TransferRequest;
import com.productwarehouse.network.entity.NetworkAccount;
import com.productwarehouse.network.repository.NetworkAccountRepository;
import com.productwarehouse.network.repository.NetworkAuditRepository;
import com.productwarehouse.network.repository.NetworkImportRepository;
import com.productwarehouse.network.repository.NetworkOutgoingRepository;
import com.productwarehouse.product.entity.Product;
import com.productwarehouse.product.entity.ProductStatus;
import com.productwarehouse.product.repository.ProductRepository;
import com.productwarehouse.product.service.ProductService;
import com.productwarehouse.security.DataScope;
import com.productwarehouse.security.DataScopeService;
import com.productwarehouse.security.UserPrincipal;
import jakarta.validation.Validator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Service-level contract for the send path that does not need a running auth-agent:
 * archived history must never be packaged or sent, even if an API caller bypasses the UI.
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

    private NetworkTransferService service;
    private UserPrincipal actor;
    private final ObjectMapper mapper = new ObjectMapper();

    @BeforeEach
    void setUp() throws Exception {
        AppProperties properties = new AppProperties();
        properties.getNetwork().setEnabled(true);
        service = new NetworkTransferService(properties, agent, mapper, validator, mediaStorage, productService,
                productRepository, dataScopeService, accountRepository, outgoingRepository, importRepository,
                auditRepository);
        actor = new UserPrincipal(1L, "admin", "管理员", 1L, "总部", "/1",
                Set.of("ADMIN"), Set.of("product:write"), Set.of());
        NetworkAccount account = new NetworkAccount();
        account.setNetworkUid("local-account-uid");
        account.setHandle("admin@localnode");
        when(accountRepository.findByLocalUserId(1L)).thenReturn(Optional.of(account));
        when(agent.status()).thenReturn(mapper.readTree("{\"initialized\":true,\"nodeId\":\"local-node\"}"));
        when(agent.nodes()).thenReturn(mapper.readTree(
                "[{\"nodeId\":\"target-node\",\"nodeCode\":\"TGT001\",\"nodeName\":\"目标设备\"}]"));
        when(dataScopeService.resolve(actor)).thenReturn(new DataScope(true, Set.of()));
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
}
