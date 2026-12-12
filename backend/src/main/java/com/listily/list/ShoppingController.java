package com.listily.list;

import com.listily.common.CurrentUser;
import com.listily.list.ListDtos.BudgetRequest;
import com.listily.list.ListDtos.Shopping;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/shopping")
public class ShoppingController {
    private final ListService lists;

    public ShoppingController(ListService lists) {
        this.lists = lists;
    }

    @GetMapping
    public Shopping shopping(@AuthenticationPrincipal Jwt jwt) {
        return lists.shopping(CurrentUser.id(jwt));
    }

    @PutMapping("/budget")
    public Shopping budget(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody BudgetRequest req) {
        return lists.setBudget(CurrentUser.id(jwt), req.budget());
    }
}
