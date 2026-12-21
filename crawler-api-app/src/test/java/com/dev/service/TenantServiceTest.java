package com.dev.service;

import com.dev.domain.Tenant;
import com.dev.domain.TenantUser;
import com.dev.domain.User;
import com.dev.repository.TenantRepository;
import com.dev.repository.TenantUserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.NoSuchElementException;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TenantServiceTest {

    private final TenantRepository tenants = mock(TenantRepository.class);
    private final TenantUserRepository members = mock(TenantUserRepository.class);
    private final TenantService service = new TenantService(
            tenants, members, mock(JdbcTemplate.class), mock(TenantMigrationService.class));

    private final Tenant tenant = new Tenant();
    private final User member = new User();
    private final User stranger = new User();

    @BeforeEach
    void setUp() {
        tenant.setId(10L);
        member.setId(1L);
        stranger.setId(2L);
        when(tenants.findById(10L)).thenReturn(Optional.of(tenant));
        when(tenants.findByTenantId("tenant_a")).thenReturn(Optional.of(tenant));
        when(members.findByUserIdAndTenantId(1L, 10L)).thenReturn(Optional.of(new TenantUser()));
    }

    @Test
    void memberCanReadTenant() {
        assertSame(tenant, service.getTenantById(10L, member));
        assertSame(tenant, service.getTenantByTenantId("tenant_a", member));
    }

    @Test
    void strangerGetsNotFound() {
        assertThrows(NoSuchElementException.class, () -> service.getTenantById(10L, stranger));
        assertThrows(NoSuchElementException.class, () -> service.getTenantByTenantId("tenant_a", stranger));
    }
}
