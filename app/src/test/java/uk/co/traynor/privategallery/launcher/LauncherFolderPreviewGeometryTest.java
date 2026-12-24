package uk.co.traynor.privategallery.launcher;

import org.junit.Test;

public final class LauncherFolderPreviewGeometryTest {
    private static int checks;
    private static void verify(boolean condition, String label) {
        if (!condition) throw new AssertionError(label);
        checks++;
    }

    @Test public void everyRoundedMaskAdmitsCenteredPreviewSquare() {
        for(float size : new float[]{16,28,32,37.4f,44,56,68,82,120}) {
            for(float corner : new float[]{0,.23f,.30f,.41f,.5f}) {
                for(float request : new float[]{.8f,.88f,1f}) {
                    float preview = LauncherFolderPreviewGeometry.fit(size,corner,request);
                    float radius = size*corner;
                    float inner = size/2f-radius;
                    float excess = Math.max(0, preview/2f-inner);
                    verify(preview >= 0 && preview <= size*request + .0001f,"bounded square");
                    verify(Math.hypot(excess,excess) <= radius + .001f,"mask-corner containment");
                }
            }
        }
        for(float invalid : new float[]{Float.NaN,Float.NEGATIVE_INFINITY,0,-1})
            verify(LauncherFolderPreviewGeometry.fit(invalid,.5f,.88f)==0,"invalid side");
        verify(LauncherFolderPreviewGeometry.fit(56,.6f,.88f)==0,"invalid corner");
        verify(LauncherFolderPreviewGeometry.fit(56,.5f,Float.NaN)==0,"invalid request");
    }

    @Test public void gridDimensionsAreBoundedAndDenseFallbackIsStable() {
        for(float side : new float[]{0,16,20,24,28,32,40,50,70,100}) {
            for(int request : new int[]{2,3,4}) {
                for(float scale : new float[]{.82f,.93f,1f}) {
                    int columns = LauncherFolderPreviewGeometry.columns(side,request,scale);
                    float gap = LauncherFolderPreviewGeometry.gap(side,columns);
                    float cell = LauncherFolderPreviewGeometry.cell(side,columns);
                    verify(columns==2 || columns==3,"known grid");
                    verify(columns==3 ? request==3 && cell*scale >=9f : true,"readability floor");
                    verify(columns==2 ? request!=3 || LauncherFolderPreviewGeometry.cell(side,3)*scale <9f : true,"exact fallback");
                    verify(cell>=0 && gap>=0 && cell*columns+gap*(columns-1)<=side+.001f,"all cells fit");
                }
            }
        }
        verify(LauncherFolderPreviewGeometry.columns(60,2,1)==2,"default stays 2");
        verify(LauncherFolderPreviewGeometry.columns(60,3,1)==3,"normal dense");
        verify(LauncherFolderPreviewGeometry.columns(18,3,1)==2,"tiny fallback");
        verify(LauncherFolderPreviewGeometry.columns(Float.NaN,3,1)==2,"invalid side");
        verify(LauncherFolderPreviewGeometry.columns(60,3,Float.NaN)==2,"invalid scale");
    }

    public static void main(String[] args) {
        LauncherFolderPreviewGeometryTest t = new LauncherFolderPreviewGeometryTest();
        t.everyRoundedMaskAdmitsCenteredPreviewSquare();
        t.gridDimensionsAreBoundedAndDenseFallbackIsStable();
        System.out.println("Folder preview geometry: " + checks + " assertions passed (2 methods)");
    }
}
