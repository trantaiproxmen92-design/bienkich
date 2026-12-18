/**
 * Lightweight, XSS-safe Markdown renderer tailored for Film Production AI Meeting Rooms:
 * - Headings, bold, italic, inline code, blockquotes, lists
 * - Markdown tables (Shot List / Storyboard)
 * - Fenced code blocks (special styling for ```screenplay / ```plaintext)
 * - Inline Hex Color Swatches (#2C3E50, #E67E22, etc.)
 * - Audio Script Tags ([AMB], [SFX], [MUSIC], [VO / THOẠI...], [SILENCE...])
 */
window.StudioMarkdown = (function () {
    function escapeHtml(str) {
        return String(str)
            .replace(/&/g, "&amp;")
            .replace(/</g, "&lt;")
            .replace(/>/g, "&gt;")
            .replace(/"/g, "&quot;")
            .replace(/'/g, "&#39;");
    }

    function renderInline(raw) {
        const codePlaceholders = [];
        let s = escapeHtml(raw);

        // Protect inline code spans first
        s = s.replace(/`([^`]+)`/g, function (_, inner) {
            const idx = codePlaceholders.length;
            let rendered;
            if (/^#[0-9A-Fa-f]{6}$/.test(inner.trim())) {
                const hex = inner.trim();
                rendered = '<span class="hex-swatch"><span class="hex-dot" style="background:' + hex + '"></span>' + hex + '</span>';
            } else if (/^\[(?:AMB|SFX|MUSIC|VO|THOẠI|SILENCE)[^\]]*\]:?$/i.test(inner.trim())) {
                const cleaned = inner.trim().replace(/:$/, "");
                rendered = formatAudioTag(cleaned) + (inner.trim().endsWith(":") ? ":" : "");
            } else {
                rendered = "<code>" + inner + "</code>";
            }
            codePlaceholders.push(rendered);
            return "\u0000CODE" + idx + "\u0000";
        });

        // Bold & italic
        s = s.replace(/\*\*([^*]+)\*\*/g, "<strong>$1</strong>");
        s = s.replace(/\*([^*]+)\*/g, "<em>$1</em>");

        // Bare hex codes outside code spans (e.g. #2C3E50)
        s = s.replace(/(^|[\s(])(#[0-9A-Fa-f]{6})(?=[\s).,;:]|$)/g, function (_, pre, hex) {
            return pre + '<span class="hex-swatch"><span class="hex-dot" style="background:' + hex + '"></span>' + hex + '</span>';
        });

        // Bare audio tags outside code spans
        s = s.replace(/\[(AMB|SFX|MUSIC|VO\s*\/\s*THOẠI[^\]]*|THOẠI[^\]]*|SILENCE[^\]]*)\]/g, function (full) {
            return formatAudioTag(full);
        });

        // Restore code placeholders
        s = s.replace(/\u0000CODE(\d+)\u0000/g, function (_, idx) {
            return codePlaceholders[Number(idx)] || "";
        });

        return s;
    }

    function formatAudioTag(tagText) {
        const upper = tagText.toUpperCase();
        let cls = "sfx";
        if (upper.startsWith("[AMB")) cls = "amb";
        else if (upper.startsWith("[MUSIC")) cls = "music";
        else if (upper.startsWith("[VO") || upper.startsWith("[THOẠI")) cls = "vo";
        else if (upper.startsWith("[SILENCE")) cls = "silence";
        return '<span class="audio-tag ' + cls + '">' + tagText + "</span>";
    }

    function isTableSeparator(line) {
        return /^\s*\|?\s*:?-{2,}:?\s*(\|\s*:?-{2,}:?\s*)+\|?\s*$/.test(line);
    }

    function splitTableRow(line) {
        let trimmed = line.trim();
        if (trimmed.startsWith("|")) trimmed = trimmed.substring(1);
        if (trimmed.endsWith("|")) trimmed = trimmed.substring(0, trimmed.length - 1);
        return trimmed.split("|").map(cell => cell.trim());
    }

    function render(markdown) {
        if (!markdown) return "";
        const lines = String(markdown).replace(/\r\n/g, "\n").split("\n");
        const out = [];
        let i = 0;

        while (i < lines.length) {
            const line = lines[i];

            // Blank line
            if (!line.trim()) {
                i++;
                continue;
            }

            // Fenced code / screenplay block
            const fenceMatch = line.match(/^```([a-zA-Z0-9_-]*)\s*$/);
            if (fenceMatch) {
                const lang = (fenceMatch[1] || "").toLowerCase();
                const buf = [];
                i++;
                while (i < lines.length && !lines[i].startsWith("```")) {
                    buf.push(lines[i]);
                    i++;
                }
                i++; // consume closing fence
                const isScreenplay = lang === "screenplay" || /INT\.|EXT\./.test(buf.join("\n"));
                const preClass = isScreenplay ? ' class="screenplay-block"' : "";
                out.push("<pre" + preClass + "><code>" + escapeHtml(buf.join("\n")) + "</code></pre>");
                continue;
            }

            // Headings
            const headingMatch = line.match(/^(#{1,4})\s+(.*)$/);
            if (headingMatch) {
                const level = headingMatch[1].length;
                out.push("<h" + level + ">" + renderInline(headingMatch[2].trim()) + "</h" + level + ">");
                i++;
                continue;
            }

            // Horizontal rule
            if (/^\s*([-*_])\1{2,}\s*$/.test(line)) {
                out.push("<hr>");
                i++;
                continue;
            }

            // Markdown table
            if (line.includes("|") && i + 1 < lines.length && isTableSeparator(lines[i + 1])) {
                const headers = splitTableRow(line);
                i += 2;
                const rows = [];
                while (i < lines.length && lines[i].trim() && lines[i].includes("|")) {
                    rows.push(splitTableRow(lines[i]));
                    i++;
                }
                let html = '<div class="md-table-wrap"><table><thead><tr>';
                headers.forEach(h => {
                    html += "<th>" + renderInline(h) + "</th>";
                });
                html += "</tr></thead><tbody>";
                rows.forEach(r => {
                    html += "<tr>";
                    for (let c = 0; c < headers.length; c++) {
                        html += "<td>" + renderInline(r[c] || "") + "</td>";
                    }
                    html += "</tr>";
                });
                html += "</tbody></table></div>";
                out.push(html);
                continue;
            }

            // Blockquote
            if (/^\s*>\s?/.test(line)) {
                const qLines = [];
                while (i < lines.length && /^\s*>\s?/.test(lines[i])) {
                    qLines.push(lines[i].replace(/^\s*>\s?/, ""));
                    i++;
                }
                out.push("<blockquote>" + qLines.map(renderInline).join("<br>") + "</blockquote>");
                continue;
            }

            // Unordered list
            if (/^\s*[-*•]\s+/.test(line)) {
                const items = [];
                while (i < lines.length && /^\s*[-*•]\s+/.test(lines[i])) {
                    items.push("<li>" + renderInline(lines[i].replace(/^\s*[-*•]\s+/, "")) + "</li>");
                    i++;
                }
                out.push("<ul>" + items.join("") + "</ul>");
                continue;
            }

            // Ordered list
            if (/^\s*\d+\.\s+/.test(line)) {
                const items = [];
                while (i < lines.length && /^\s*\d+\.\s+/.test(lines[i])) {
                    items.push("<li>" + renderInline(lines[i].replace(/^\s*\d+\.\s+/, "")) + "</li>");
                    i++;
                }
                out.push("<ol>" + items.join("") + "</ol>");
                continue;
            }

            // Regular paragraph
            const pLines = [];
            while (
                i < lines.length &&
                lines[i].trim() &&
                !lines[i].startsWith("```") &&
                !/^(#{1,4})\s+/.test(lines[i]) &&
                !/^\s*[-*•]\s+/.test(lines[i]) &&
                !/^\s*\d+\.\s+/.test(lines[i]) &&
                !/^\s*>\s?/.test(lines[i]) &&
                !(lines[i].includes("|") && i + 1 < lines.length && isTableSeparator(lines[i + 1]))
            ) {
                pLines.push(lines[i]);
                i++;
            }
            out.push("<p>" + pLines.map(renderInline).join("<br>") + "</p>");
        }

        return '<div class="md-body">' + out.join("") + "</div>";
    }

    return { render, escapeHtml };
})();
