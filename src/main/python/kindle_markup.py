"""Keep MOBI 6 jump targets safe for old Kindle readers.

Some Kindle firmware starts MOBI filepos jumps one byte into the target,
so pointing a link straight at a tag such as `<p height="1em" width="0pt">`
or `<a name="..."></a>` displays the rest of the tag as text. Put a harmless
separator byte before every target tag and point the link at that separator,
and keep empty anchors outside the block elements they identify.
"""

_PATCHED = False


def apply():
    global _PATCHED
    if _PATCHED:
        return
    from lxml import etree
    from ebook_converter import constants as const
    from ebook_converter.ebooks.oeb import base
    from ebook_converter.ebooks.mobi.writer2.serializer import Serializer

    xhtml_ns = const.XHTML_NS
    body_tag = '{%s}body' % xhtml_ns
    anchor_tag = '{%s}a' % xhtml_ns
    original_serialize_elem = Serializer.serialize_elem

    def move_leading_anchors(parent):
        for child in list(parent):
            move_leading_anchors(child)
        for element in list(parent):
            if not isinstance(element.tag, str):
                continue
            if element.text is not None and element.text.strip():
                continue
            children = list(element)
            if not children:
                continue
            first = children[0]
            anchor_id = first.get('id') if first.tag == anchor_tag else None
            if not anchor_id:
                continue
            element.remove(first)
            first.set('name', anchor_id)
            parent.insert(parent.index(element), first)

    def serialize_item(self, item):
        buf = self.buf
        if not item.linear:
            self.breaks.append(buf.tell() - 1)
        body = item.data.find(body_tag)
        if body is not None:
            move_leading_anchors(body)
        offset = buf.tell()
        self.id_offsets[base.urlnormalize(item.href)] = offset
        # The target starts at a harmless whitespace byte before the first tag.
        buf.write(b'\n')
        if item.is_section_start:
            buf.write(b'<a ></a> ')
        if item.is_article_start:
            buf.write(b'<a ></a> <a ></a>')
        if body is not None:
            for elem in body:
                self.serialize_elem(elem, item)
        if self.write_page_breaks_after_item:
            buf.write(b'<mbp:pagebreak/>')
        if item.is_article_end:
            buf.write(b'<a ></a> <a ></a>')
        if item.is_section_end:
            buf.write(b' <a ></a>')
        self.anchor_offset = None

    def serialize_elem(self, elem, item, *args, **kwargs):
        anchor_id = elem.get('id') if isinstance(elem.tag, str) else None
        if not anchor_id:
            return original_serialize_elem(self, elem, item, *args, **kwargs)
        self.anchor_offset = None
        key = base.urlnormalize('%s#%s' % (item.href, anchor_id))
        existed = key in self.id_offsets
        buf = self.buf
        offset = buf.tell()
        buf.write(b'\n')
        result = original_serialize_elem(self, elem, item, *args, **kwargs)
        if not existed:
            self.id_offsets[key] = offset
        return result

    Serializer.serialize_item = serialize_item
    Serializer.serialize_elem = serialize_elem
    _PATCHED = True
