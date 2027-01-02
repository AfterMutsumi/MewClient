package me.eldodebug.soar.utils.file.filter;

import java.io.File;
import java.util.Locale;

import javax.swing.filechooser.FileFilter;

import me.eldodebug.soar.utils.file.FileUtils;

public class ImageFileFilter extends FileFilter {

    @Override
    public boolean accept(File file) {
        if (file.isDirectory()) {
            return true;
        }
        return file.isFile() && FileUtils.isImageFile(file.getName().toLowerCase(Locale.ROOT));
    }

    @Override
    public String getDescription() {
        return "Images (*.png, *.jpg, *.jpeg)";
    }
}
