package com.toystore.controller;

import com.toystore.service.NoSqlDemoService;
import com.toystore.service.NoSqlSyncService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
@RequiredArgsConstructor
public class NoSqlController {
    private final NoSqlDemoService demoService;
    private final NoSqlSyncService syncService;

    @GetMapping("/admin/nosql")
    public String noSql(Model model) {
        model.addAttribute("connections", demoService.connectionStatuses());
        model.addAttribute("queryResults", demoService.predefinedQueryResults());
        model.addAttribute("viewCounts", demoService.dailyViewCounts());
        model.addAttribute("recentOrders", demoService.recentOrders());
        model.addAttribute("pageTitle", "NoSQL – ToyStore");
        return "admin/nosql";
    }

    @PostMapping("/admin/nosql/dong-bo")
    public String synchronize(RedirectAttributes attributes) {
        try {
            attributes.addFlashAttribute("adminMessage", syncService.synchronize());
        } catch (Exception exception) {
            attributes.addFlashAttribute("adminError",
                "Đồng bộ chưa hoàn tất: " + exception.getMessage());
        }
        return "redirect:/admin/nosql";
    }
}
