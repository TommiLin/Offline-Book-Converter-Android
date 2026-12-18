"""Keep MOBI 6 jump targets outside block tags for old Kindle readers.

MOBI is stateless: jumping to a filepos that points directly at a generated
block tag such as `<p height="1em" width="0pt">` can make older Kindle
firmware display the tag text above the heading. Put an empty anchor before
each target block and point all links at that anchor instead.
"""

_PATCHED = False


def apply():
    global _PATCHED
    if _PATCHED:
        return
    from lxml import etree
    from ebook_converter import constants as const
    from ebook_converter.ebooks.mobi.writer2.serializer import Serializer

    xhtml_ns = const.XHTML_NS
    body_tag = '{%s}body' % xhtml_ns
    anchor_tag = '{%s}a' % xhtml_ns
    original_serialize_item = Serializer.serialize_item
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
        body = item.data.find(body_tag)
        if body is not None:
            move_leading_anchors(body)
            marker = etree.Element(anchor_tag)
            marker.set('name', 'obc-start')
            body.insert(0, marker)
        return original_serialize_item(self, item)

    def serialize_elem(self, elem, item, *args, **kwargs):
        if isinstance(elem.tag, str) and elem.get('id'):
            self.anchor_offset = None
        return original_serialize_elem(self, elem, item, *args, **kwargs)

    Serializer.serialize_item = serialize_item
    Serializer.serialize_elem = serialize_elem
    _PATCHED = True
