ALTER TABLE barcodes
    DROP CONSTRAINT barcodes_isbn_fkey,
    ADD CONSTRAINT barcodes_isbn_fkey FOREIGN KEY ("isbn") REFERENCES books ("isbn") ON UPDATE CASCADE ON DELETE CASCADE;

ALTER TABLE user_books
    DROP CONSTRAINT user_books_isbn_fkey,
    ADD CONSTRAINT user_books_isbn_fkey FOREIGN KEY ("isbn") REFERENCES books ("isbn") ON UPDATE CASCADE ON DELETE CASCADE;

ALTER TABLE purgatory
    DROP CONSTRAINT purgatory_resolved_isbn_fkey,
    ADD CONSTRAINT purgatory_resolved_isbn_fkey FOREIGN KEY ("resolved_isbn") REFERENCES books ("isbn") ON UPDATE CASCADE ON DELETE SET NULL;
