package cn.campus.competition;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
class PageController {
    @GetMapping({"/auth", "/profile/email", "/mine", "/profile/edit", "/members/{username}", "/teams/new", "/teams/{id}",
            "/teams/{id}/edit", "/teams/{id}/workspace", "/experiments", "/notifications", "/admin"})
    String page() {
        return "forward:/index.html";
    }
}
