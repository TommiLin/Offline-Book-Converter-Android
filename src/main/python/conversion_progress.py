def convert_book(input_path, output_path, callback, *extra_args):
    import shutil
    from ebook_converter import logging
    from ebook_converter.customize.conversion import OptionRecommendation
    from ebook_converter.ebooks.conversion.plumber import Plumber
    from ebook_converter_lib.bridge import _parse_extra_args
    from ebook_converter.ptempfile import base_dir

    def report(fraction, message=""):
        callback.update(float(fraction))

    try:
        plumber = Plumber(input_path, output_path, logging.default_log, report_progress=report)
        options = _parse_extra_args(extra_args)
        unknown = [name for name in options if not plumber.get_option_by_name(name)]
        if unknown:
            raise ValueError("Unknown options: " + ", ".join(unknown))
        plumber.merge_ui_recommendations([
            (name, value, OptionRecommendation.HIGH) for name, value in options.items()
        ])
        plumber.run()
        return {"success": True}
    finally:
        shutil.rmtree(base_dir(), ignore_errors=True)
