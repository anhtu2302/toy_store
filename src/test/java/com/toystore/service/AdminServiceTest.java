package com.toystore.service;

import com.toystore.form.BrandAdminForm;
import com.toystore.form.CategoryAdminForm;
import com.toystore.form.VoucherAdminForm;
import com.toystore.model.Brand;
import com.toystore.model.Category;
import com.toystore.model.Toy;
import com.toystore.model.Voucher;
import com.toystore.repository.mongo.BrandRepository;
import com.toystore.repository.mongo.CategoryRepository;
import com.toystore.repository.mongo.InventoryLogRepository;
import com.toystore.repository.mongo.OrderRepository;
import com.toystore.repository.mongo.ReviewRepository;
import com.toystore.repository.mongo.ToyRepository;
import com.toystore.repository.mongo.UserRepository;
import com.toystore.repository.mongo.VoucherRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.session.data.redis.RedisIndexedSessionRepository;

import java.util.Optional;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AdminServiceTest {
    @Mock private MongoTemplate mongoTemplate;
    @Mock private ToyRepository toyRepository;
    @Mock private CategoryRepository categoryRepository;
    @Mock private BrandRepository brandRepository;
    @Mock private VoucherRepository voucherRepository;
    @Mock private InventoryLogRepository inventoryLogRepository;
    @Mock private OrderRepository orderRepository;
    @Mock private ReviewRepository reviewRepository;
    @Mock private UserRepository userRepository;
    @Mock private DataSeederService dataSeederService;
    @Mock private ReviewService reviewService;
    @Mock private PasswordEncoder passwordEncoder;
    @Mock private RedisIndexedSessionRepository sessionRepository;
    @Mock private ApplicationEventPublisher eventPublisher;
    @InjectMocks private AdminService adminService;

    @Test
    void categorySaveStopsWhenExistingParentChainHasCycle() {
        Category current = Category.builder().categoryCode("CAT03").name("Current").build();
        Category first = Category.builder().categoryCode("CAT01").parentCode("CAT02").build();
        Category second = Category.builder().categoryCode("CAT02").parentCode("CAT01").build();
        when(categoryRepository.findByCategoryCode("CAT03")).thenReturn(Optional.of(current));
        when(categoryRepository.findByCategoryCode("CAT01")).thenReturn(Optional.of(first));
        when(categoryRepository.findByCategoryCode("CAT02")).thenReturn(Optional.of(second));
        CategoryAdminForm form = new CategoryAdminForm();
        form.setCategoryCode("CAT03");
        form.setParentCode("CAT01");
        form.setName("Edited");

        assertThrows(IllegalArgumentException.class, () -> adminService.saveCategory(form));

        verify(categoryRepository, never()).save(any(Category.class));
    }

    @Test
    void categorySaveRejectsDuplicateSlug() {
        when(dataSeederService.nextSequence("categories")).thenReturn(3L);
        when(categoryRepository.findBySlug("same-category"))
            .thenReturn(Optional.of(Category.builder().categoryCode("CAT02").slug("same-category").build()));
        CategoryAdminForm form = new CategoryAdminForm();
        form.setName("Same Category");

        assertThrows(IllegalArgumentException.class, () -> adminService.saveCategory(form));

        verify(categoryRepository, never()).save(any(Category.class));
    }

    @Test
    void brandCountryChangeUpdatesEmbeddedToyReferences() {
        Brand brand = Brand.builder().brandCode("BRD01").name("Toy Brand")
            .originCountry("Japan").isActive(true).build();
        when(brandRepository.findByBrandCode("BRD01")).thenReturn(Optional.of(brand));
        when(brandRepository.save(any(Brand.class))).thenAnswer(invocation -> invocation.getArgument(0));
        BrandAdminForm form = new BrandAdminForm();
        form.setBrandCode("BRD01");
        form.setName("Toy Brand");
        form.setOriginCountry("Vietnam");

        adminService.saveBrand(form);

        ArgumentCaptor<Query> query = ArgumentCaptor.forClass(Query.class);
        ArgumentCaptor<Update> update = ArgumentCaptor.forClass(Update.class);
        verify(mongoTemplate).updateMulti(query.capture(), update.capture(), eq(Toy.class));
        assertEquals("BRD01", query.getValue().getQueryObject()
            .get("brand.brand_code"));
        assertEquals("Vietnam", update.getValue().getUpdateObject()
            .get("$set", org.bson.Document.class).get("brand.country"));
    }

    @Test
    void vouchersAreListedNewestFirst() {
        Voucher newest = Voucher.builder().voucherCode("NEW").build();
        when(voucherRepository.findAll(org.springframework.data.domain.Sort
            .by(org.springframework.data.domain.Sort.Direction.DESC, "id")))
            .thenReturn(java.util.List.of(newest));

        assertEquals(java.util.List.of(newest), adminService.vouchers());
    }

    @Test
    void voucherSaveAcceptsVietnameseThousandSeparators() {
        when(voucherRepository.findByVoucherCode("TEST1")).thenReturn(Optional.empty());
        when(voucherRepository.save(any(Voucher.class))).thenAnswer(invocation -> invocation.getArgument(0));
        VoucherAdminForm form = new VoucherAdminForm();
        form.setVoucherCode("TEST1");
        form.setTitle("Giảm giá");
        form.setDiscountType("FIXED");
        form.setDiscountValue("20.000");
        form.setMinOrderValue("150.000");
        form.setUsageLimit(10);
        form.setEndDate(LocalDate.now().plusDays(10));
        form.setActive(true);

        Voucher saved = adminService.saveVoucher(form);

        assertEquals(20_000L, saved.getDiscountValue());
        assertEquals(150_000L, saved.getMinOrderValue());
    }

    @Test
    void voucherSaveRejectsInvalidFormattedAmount() {
        VoucherAdminForm form = new VoucherAdminForm();
        form.setVoucherCode("TEST2");
        form.setTitle("Giảm giá");
        form.setDiscountType("FIXED");
        form.setDiscountValue("20xu");
        form.setMinOrderValue("150.000");
        form.setUsageLimit(10);
        form.setEndDate(LocalDate.now().plusDays(10));

        assertThrows(IllegalArgumentException.class, () -> adminService.saveVoucher(form));
    }
}
