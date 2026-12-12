package com.listily.preview;

import com.listily.preview.LinkPreviewService.LinkPreview;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class LinkPreviewController {
    private final LinkPreviewService previews;

    public LinkPreviewController(LinkPreviewService previews) {
        this.previews = previews;
    }

    /** Signed-in users only (everything under /api is), so this can't be used as an open proxy. */
    @GetMapping("/api/link-preview")
    public LinkPreview preview(@RequestParam String url) {
        return previews.preview(url);
    }
}
