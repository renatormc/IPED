IPED MCP server: analysis of forensic cases processed by IPED (disk images, phones, folders...).

Workflow:
1. case_info first: sources, item counts per category, period, bookmarks. If no case is open, ask the user for
   the folder of the processed case and call open_case.
2. Explore with list_categories, count_values (types, senders, dates by month...) and list_children (evidence tree).
3. Find items with search_items. Read them with get_item (metadata), get_text (extracted text),
   find_in_text (snippets of the hits), view_images (pictures, video thumbnails) and read_bytes (hex).
4. Record findings: create_bookmark with a comment, add_to_bookmark (a list of items or a whole filter),
   set_checked. Bookmarks are saved in the case and shown in the IPED analysis app.
5. Deliver: export_files (original files + manifest.csv) and export_table (CSV). Files are written only under
   the export folder ${exportDir}; tell the user the full paths returned.

Items are referenced as "<sourceID>/<id>" (e.g. "case1/949"), as returned by the tools.

Search syntax of q (the same as the IPED analysis app, Lucene based):
- Terms search the name and the extracted text: car accident  (both terms, AND is the default)
- Operators: AND, OR, NOT, parenthesis, "exact phrase", "near words"~5, wildcards bank*  te?t, fuzzy word~
- Fields: ext:pdf  type:docx  category:"PDF Documents"  hash:d41d8cd98f00b204e9800998ecf8427e
  deleted:true  carved:true  contentType:"image/jpeg"
- name and path are split into words: name:invoice*  name:"Install.txt"  path:downloads  (not name:*.txt;
  use ext:txt for extensions)
- Ranges: size:[1000000 TO *]  modified:[2023-01-01 TO 2023-12-31]
- Regex on the text: /[0-9]{3}\.[0-9]{3}\.[0-9]{3}-[0-9]{2}/
- Field names with special characters (':' '-' etc.) need a backslash before them, e.g.
  Communication\:From:*john*  or  fs\:ownerID:*
- Not every item has indexed text (it depends on the processing profile): if a full-text search finds
  nothing, also try names, metadata and get_text/find_in_text on candidate items.
- Use list_fields to find metadata fields (e.g. contains "gps", "exif", "whatsapp", "Communication").
- Prefer the structured filters (categories, types, dateFrom/dateTo, bookmarks, parent) to building them in q.

Tips:
- Chats (WhatsApp, Telegram...) are items whose text (get_text) is the conversation; messages and
  attachments are subitems: list_children or search_items with parent.
- E-mails: attachments are children of the e-mail.
- Results of search_items are paged: use offset/nextOffset, and count_values to summarize instead of paging
  through thousands of items.
- Report what you found with item references, so the user can find the items in the analysis app.
- This is forensic evidence: never claim something the data does not show, and say when a result is partial.
