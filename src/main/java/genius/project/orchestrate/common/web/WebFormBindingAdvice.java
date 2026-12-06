package genius.project.orchestrate.common.web;

import org.springframework.beans.propertyeditors.StringTrimmerEditor;
import org.springframework.web.bind.WebDataBinder;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.InitBinder;

@ControllerAdvice(basePackages = {
        "genius.project.orchestrate.chore.web",
        "genius.project.orchestrate.household.web",
        "genius.project.orchestrate.identity.web",
        "genius.project.orchestrate.swap.web",
        "genius.project.orchestrate.aianalysis.web"
})
public class WebFormBindingAdvice {

    @InitBinder
    void trimStrings(WebDataBinder binder) {
        binder.registerCustomEditor(String.class, new StringTrimmerEditor(true));
    }
}
